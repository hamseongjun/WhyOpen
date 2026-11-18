package com.example.whyopen.popup;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.MainActivity;
import com.example.whyopen.R;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.setup.PermissionHelper;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 실행 감지 서비스 ("경비원").
 * 화면이 켜져 있는 동안 0.5초마다 "지금 맨 앞에 있는 앱"을 확인해서
 *  - 추적 앱이 켜지면  → repo.onAppOpened() 로 기록을 시작하고, 필요하면 이유 팝업을 띄운다
 *  - 추적 앱에서 나가면 → repo.onAppClosed() 로 기록을 끝낸다
 * 상주 알림(기록 중 · 살펴보는 앱 수 · 오늘 기록 수)도 여기서 관리한다.
 *
 * 스레드 규칙: 앱 확인(시스템에 물어보기)만 별도 스레드에서 하고,
 *              상태를 바꾸는 일은 전부 메인 스레드에서 한다.
 */
public class WatchService extends Service implements ReasonPopup.Listener {

    private static final String TAG = "WatchService";

    /** 상주 알림의 '다시 시작' 버튼 */
    public static final String ACTION_RESUME = "com.example.whyopen.action.RESUME";

    private static final String CHANNEL_ID = "watch";
    private static final int NOTIFICATION_ID = 1;

    /** 맨 앞 앱을 확인하는 간격. 팝업을 1초 안에 띄우기 위해 0.5초 */
    private static final long POLL_INTERVAL_MS = 500L;
    /** 사용 중인 세션이 있을 때 '살아 있음' 시각을 저장하는 간격 */
    private static final long HEARTBEAT_INTERVAL_MS = 15_000L;
    /** 서비스가 다시 시작됐을 때, 지금 맨 앞 앱을 찾으려고 되돌아볼 시간 */
    private static final long LOOK_BACK_MS = 30L * 60 * 1000;

    // UsageEvents의 이벤트 종류 (이름이 API 버전에 따라 달라서 숫자로 둔다)
    private static final int EVENT_ACTIVITY_RESUMED = 1;   // 어떤 앱 화면이 맨 앞으로 나옴

    /** 서비스를 켠다. 기록을 꺼 뒀거나, 온보딩이 안 끝났거나, 필수 권한이 없으면 아무것도 하지 않는다 */
    public static void start(Context context) {
        if (!AppPrefs.isRecordingEnabled(context)) return;
        if (!AppPrefs.isOnboardingDone(context) || !PermissionHelper.hasRequired(context)) return;
        try {
            ContextCompat.startForegroundService(context, new Intent(context, WatchService.class));
        } catch (RuntimeException e) {
            // 시스템이 백그라운드에서의 시작을 막은 경우: 다음에 앱을 열 때 다시 시도된다
            Log.w(TAG, "서비스를 시작하지 못함", e);
        }
    }

    /** 서비스를 끈다 (설정의 '기록 켜기'를 껐을 때). 쓰던 기록은 그 시각으로 마무리된다 */
    public static void stop(Context context) {
        context.stopService(new Intent(context, WatchService.class));
    }

    private UsageRepository repo;
    private UsageStatsManager usageStats;
    private NotificationManager notifications;
    private final Handler main = new Handler(Looper.getMainLooper());

    // ---- 확인용 스레드 ----
    private HandlerThread pollThread;
    private Handler pollHandler;
    private volatile boolean polling;
    private boolean firstPoll = true;
    private long queryFrom;          // 다음 확인 때 이 시각 이후의 이벤트만 읽는다 (확인용 스레드에서만 사용)

    // ---- 상태 (메인 스레드에서만 읽고 쓴다) ----
    /** 추적 앱 (패키지 이름 → 추적 앱) */
    private final Map<String, TrackedApp> tracked = new HashMap<>();
    /** 지금 맨 앞에 있는 앱. 화면이 꺼져 있거나 아직 모르면 null */
    private String currentPkg;
    /** 기록 중인(세션이 열려 있는) 추적 앱. 없으면 null */
    private String openPkg;
    /** 그 기록을 시작한 시각 (repo.onAppOpened에 넘긴 값) */
    private long openedAt;
    private long lastHeartbeat;
    private ReasonPopup popup;

    // ---- DB 관찰 ----
    private LiveData<List<TrackedApp>> trackedLive;
    private LiveData<List<UsageSession>> todayLive;
    private long todayEnd;           // 오늘 자정(내일 0시). 지나면 '오늘 기록 수'를 다시 센다
    private int todayCount;

    private final Observer<List<TrackedApp>> trackedObserver = apps -> {
        tracked.clear();
        for (TrackedApp app : apps) tracked.put(app.packageName, app);
        updateNotification();
        startPolling();   // 추적 앱 목록을 한 번 받은 뒤에 확인을 시작한다
    };

    private final Observer<List<UsageSession>> todayObserver = sessions -> {
        int count = 0;
        for (UsageSession s : sessions) {
            // 선택지를 골랐거나 직접 쓴 기록만 '이유를 기록한 것'으로 센다
            if (s.reasonId != null || (s.memo != null && !s.memo.isEmpty())) count++;
        }
        todayCount = count;
        updateNotification();
    };

    /** 화면이 꺼지면 기록을 끝내고 확인을 멈춘다. 켜지면 다시 확인한다 */
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                stopPolling();
                closeOpenSession(System.currentTimeMillis());
                currentPkg = null;
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                startPolling();
            }
        }
    };

    private final Runnable pauseEndTask = this::updateNotification;

    // =====================================================================
    // 서비스 생명주기
    // =====================================================================

    @Override
    public void onCreate() {
        super.onCreate();
        repo = UsageRepository.getInstance(this);
        repo.setReopenWindowMs(AppPrefs.getReopenSeconds(this) * 1000L);   // 설정에서 정한 '같은 실행' 시간
        usageStats = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        popup = new ReasonPopup(this, repo, this);

        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        // 지난번에 비정상 종료돼 '사용 중'으로 남은 세션을 정리한다.
        // 지금 시각으로 닫으면 꺼져 있던 시간까지 사용 시간에 들어가므로, 마지막으로 살아 있던 시각으로 닫는다.
        long now = System.currentTimeMillis();
        long lastAlive = AppPrefs.getLastAlive(this);
        repo.closeStaleSessions(lastAlive > 0 && lastAlive <= now ? lastAlive : now);

        pollThread = new HandlerThread("whyopen-watch");
        pollThread.start();
        pollHandler = new Handler(pollThread.getLooper());

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        // 시스템이 보내는 방송만 받으므로 다른 앱에는 공개하지 않는다
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);

        trackedLive = repo.observeTrackedApps();
        trackedLive.observeForever(trackedObserver);
        observeToday(now);
        schedulePauseEnd(now);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_RESUME.equals(intent.getAction())) {
            AppPrefs.setPauseUntil(this, 0L);
            main.removeCallbacks(pauseEndTask);
        }
        updateNotification();
        return START_STICKY;   // 시스템이 서비스를 끄면 다시 켜 달라고 요청
    }

    @Override
    public void onDestroy() {
        stopPolling();
        long now = System.currentTimeMillis();
        closeOpenSession(now);
        AppPrefs.setLastAlive(this, now);
        popup.dismiss();
        try {
            unregisterReceiver(screenReceiver);
        } catch (IllegalArgumentException ignored) { }
        if (trackedLive != null) trackedLive.removeObserver(trackedObserver);
        if (todayLive != null) todayLive.removeObserver(todayObserver);
        main.removeCallbacksAndMessages(null);
        pollThread.quitSafely();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // =====================================================================
    // 맨 앞 앱 확인
    // =====================================================================

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!polling) return;
            final long now = System.currentTimeMillis();
            final boolean first = firstPoll;
            firstPoll = false;
            final String resumed = readLatestResumedPackage(now);
            main.post(() -> {
                if (first) onFirstCheck(resumed, now);
                else onCheck(resumed, now);
            });
            pollHandler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    private void startPolling() {
        if (polling || !isScreenOn()) return;
        polling = true;
        final long now = System.currentTimeMillis();
        pollHandler.post(() -> {
            // 처음엔 30분 전부터, 화면이 다시 켜졌을 땐 2초 전부터 읽는다
            queryFrom = firstPoll ? now - LOOK_BACK_MS : now - 2_000L;
            pollTask.run();
        });
    }

    private void stopPolling() {
        polling = false;
        if (pollHandler != null) pollHandler.removeCallbacksAndMessages(null);
    }

    /**
     * queryFrom 이후에 "맨 앞으로 나온" 앱 중 가장 마지막 것을 돌려준다. 없으면 null.
     * (확인용 스레드에서 실행)
     */
    @Nullable
    private String readLatestResumedPackage(long now) {
        String latest = null;
        long maxTime = 0L;
        try {
            UsageEvents events = usageStats.queryEvents(queryFrom, now + 1_000L);
            if (events != null) {
                UsageEvents.Event event = new UsageEvents.Event();
                while (events.hasNextEvent()) {
                    events.getNextEvent(event);
                    if (event.getTimeStamp() > maxTime) maxTime = event.getTimeStamp();
                    if (event.getEventType() == EVENT_ACTIVITY_RESUMED) latest = event.getPackageName();
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "사용 이벤트를 읽지 못함", e);
        }
        if (maxTime > 0L) {
            queryFrom = maxTime + 1;                               // 읽은 이벤트 다음부터
        } else {
            queryFrom = Math.max(queryFrom, now - 10_000L);        // 늦게 기록되는 이벤트 대비 10초 여유
        }
        return latest;
    }

    /**
     * 서비스가 막 시작됐을 때 한 번. 이미 추적 앱을 쓰는 중이었다면(시스템이 서비스를 껐다 켠 경우)
     * 팝업 없이 기록만 이어 간다.
     */
    private void onFirstCheck(@Nullable String resumed, long now) {
        if (!polling || resumed == null || isLocked()) return;
        currentPkg = resumed;
        if (!tracked.containsKey(resumed) || AppPrefs.isPaused(this, now)) return;
        openPkg = resumed;
        openedAt = now;
        heartbeat(now);
        repo.onAppOpened(resumed, now, id -> { });
    }

    /** 0.5초마다. 맨 앞 앱이 바뀌었으면 기록을 끝내고/시작한다 */
    private void onCheck(@Nullable String resumed, long now) {
        if (!polling) return;                     // 화면이 꺼진 직후에 늦게 도착한 확인 결과는 버린다
        if (openPkg != null && now - lastHeartbeat >= HEARTBEAT_INTERVAL_MS) heartbeat(now);
        if (now >= todayEnd) observeToday(now);   // 날짜가 바뀜

        if (resumed == null || resumed.equals(currentPkg)) return;
        currentPkg = resumed;

        closeOpenSession(now);                    // 이전 앱의 기록을 끝낸다

        openSession(resumed, now);
    }

    /** 추적 앱이 맨 앞에 나왔을 때: 기록을 시작하고, 필요하면 이유 팝업을 띄운다 */
    private void openSession(final String pkg, long now) {
        final TrackedApp app = tracked.get(pkg);
        if (app == null) return;                  // 추적하지 않는 앱
        if (AppPrefs.isPaused(this, now)) return; // 일시정지 중에는 기록도 팝업도 하지 않는다

        openPkg = pkg;
        openedAt = now;
        heartbeat(now);
        repo.onAppOpened(pkg, now, id -> {
            if (id == UsageRepository.NO_POPUP) return;      // 30초 안에 다시 열었고 이미 답한 경우
            if (!app.popupEnabled) return;                   // 시간만 기록하는 앱
            if (!pkg.equals(openPkg)) return;                // 그 사이에 앱을 나감
            popup.show(id, app.label);
        });
    }

    private void closeOpenSession(long now) {
        long unanswered = popup.activeSessionId();   // 팝업이 아직 답을 기다리는 중이었는가
        popup.dismiss();
        if (openPkg == null) return;
        if (unanswered >= 0) {
            // 팝업에 답하지 않고 앱을 나갔다 → 앱을 쓴 게 아니므로 이번 실행은 기록하지 않는다
            repo.discardSession(unanswered, openPkg, openedAt, now);
        } else {
            repo.onAppClosed(openPkg, now);
        }
        openPkg = null;
        heartbeat(now);
    }

    private void heartbeat(long now) {
        lastHeartbeat = now;
        AppPrefs.setLastAlive(this, now);
    }

    private boolean isScreenOn() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private boolean isLocked() {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        return !isScreenOn() || (km != null && km.isKeyguardLocked());
    }

    // =====================================================================
    // 팝업에서 온 알림 (ReasonPopup.Listener)
    // =====================================================================

    /** 팝업에서 '일시정지'를 눌렀을 때: 이번 실행은 없던 것으로 하고, 정해진 시간 동안 멈춘다 */
    @Override
    public void onPauseRequested(long sessionId) {
        long now = System.currentTimeMillis();
        long until = now + AppPrefs.getPauseMinutes(this) * 60_000L;
        AppPrefs.setPauseUntil(this, until);
        if (openPkg != null) repo.discardSession(sessionId, openPkg, openedAt, now);
        openPkg = null;
        schedulePauseEnd(now);
        updateNotification();
    }

    /** 팝업에서 뒤로 가기를 눌렀을 때: 이번 실행은 기록하지 않고, 앱을 켜지 않은 채 홈 화면으로 나간다 */
    @Override
    public void onLeaveRequested(long sessionId) {
        long now = System.currentTimeMillis();
        final String pkg = openPkg;
        if (pkg != null) repo.discardSession(sessionId, pkg, openedAt, now);
        openPkg = null;
        try {
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "홈 화면으로 나가지 못함", e);
        }
        // 시스템이 홈으로 보내 주지 않아 그 앱이 여전히 맨 앞에 있다면, 다시 기록을 시작하고 묻는다
        main.postDelayed(() -> {
            if (pkg != null && pkg.equals(currentPkg) && openPkg == null) {
                openSession(pkg, System.currentTimeMillis());
            }
        }, 1500L);
    }

    /** 일시정지가 끝나는 시각에 상주 알림 문구를 되돌린다 */
    private void schedulePauseEnd(long now) {
        main.removeCallbacks(pauseEndTask);
        long until = AppPrefs.getPauseUntil(this);
        if (until > now) main.postDelayed(pauseEndTask, until - now + 500L);
    }

    // =====================================================================
    // 상주 알림
    // =====================================================================

    /** 오늘(0시~24시) 세션을 관찰해 '오늘 이유를 기록한 횟수'를 센다 */
    private void observeToday(long now) {
        if (todayLive != null) todayLive.removeObserver(todayObserver);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long start = cal.getTimeInMillis();
        cal.add(Calendar.DAY_OF_MONTH, 1);
        todayEnd = cal.getTimeInMillis();
        todayLive = repo.observeSessions(start, todayEnd - 1);
        todayLive.observeForever(todayObserver);
    }

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW);   // 소리·진동 없이 조용히
        channel.setDescription(getString(R.string.notification_channel_desc));
        channel.setShowBadge(false);
        notifications.createNotificationChannel(channel);
    }

    private void updateNotification() {
        // 알림 권한이 없으면 시스템이 알아서 보여 주지 않는다 (서비스는 계속 동작)
        notifications.notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        long now = System.currentTimeMillis();
        boolean paused = AppPrefs.isPaused(this, now);

        PendingIntent openApp = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_whyopen)
                .setContentIntent(openApp)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);

        if (paused) {
            String time = new SimpleDateFormat("HH:mm", Locale.getDefault())
                    .format(new Date(AppPrefs.getPauseUntil(this)));
            PendingIntent resume = PendingIntent.getService(this, 1,
                    new Intent(this, WatchService.class).setAction(ACTION_RESUME),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.setContentTitle(getString(R.string.notification_paused_title))
                    .setContentText(getString(R.string.notification_paused_text, time))
                    .addAction(0, getString(R.string.notification_resume), resume);
        } else {
            String text = AppPrefs.isShowCountInNotification(this)
                    ? getString(R.string.notification_watching_text_count, tracked.size(), todayCount)
                    : getString(R.string.notification_watching_text, tracked.size());
            builder.setContentTitle(getString(R.string.notification_watching_title))
                    .setContentText(text);
        }
        return builder.build();
    }
}
