package com.example.whyopen.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 화면·서비스가 DB를 쓸 때 거치는 유일한 창구.
 * - 쓰기와 일회성 읽기: 백그라운드 스레드(io)에서 실행, 결과는 Callback으로 메인 스레드에 전달
 * - 화면용 읽기: LiveData 그대로 반환 → Activity에서 observe
 */
public class UsageRepository {

    /** 같은 앱을 이 시간 안에 다시 열면 같은 세션으로 이어 붙이고 팝업을 띄우지 않음 (기본값) */
    public static final long REOPEN_WINDOW_MS = 30_000L;

    /** 실제로 쓰는 값. 설정 화면에서 바꾸면 setReopenWindowMs()로 들어온다 (0이면 매번 새 실행) */
    private volatile long reopenWindowMs = REOPEN_WINDOW_MS;

    public void setReopenWindowMs(long millis) {
        reopenWindowMs = Math.max(0L, millis);
    }

    /** onAppOpened 결과: 팝업이 필요 없을 때 */
    public static final long NO_POPUP = -1L;

    public interface Callback<T> {
        void onResult(T result);
    }

    /** 결과가 두 개일 때 */
    public interface Callback2<A, B> {
        void onResult(A first, B second);
    }

    private static volatile UsageRepository INSTANCE;

    private final AppDao dao;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private UsageRepository(Context context) {
        dao = AppDatabase.getInstance(context).appDao();
    }

    public static UsageRepository getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (UsageRepository.class) {
                if (INSTANCE == null) INSTANCE = new UsageRepository(context);
            }
        }
        return INSTANCE;
    }

    private <T> void post(Callback<T> cb, T value) {
        if (cb != null) main.post(() -> cb.onResult(value));
    }

    // =====================================================================
    // 1) 실행 감지 서비스(팝업 담당)에서 호출
    // =====================================================================

    /**
     * 지정 앱이 '앞으로 나왔을 때' 한 번 호출 (같은 앱이 계속 켜져 있는 동안 반복 호출하지 않기).
     * 결과: 세션 id → 이 id로 팝업을 띄움 / NO_POPUP → 팝업 띄우지 않음
     * (30초 안에 다시 연 경우에도, 이유를 아직 남기지 않았으면 이전 세션 id를 돌려준다)
     */
    public void onAppOpened(String pkg, long now, Callback<Long> cb) {
        io.execute(() -> {
            UsageSession last = dao.getLastSession(pkg);
            if (last != null) {
                if (last.endTime == null) {          // 이미 사용 중으로 기록됨
                    post(cb, NO_POPUP);
                    return;
                }
                if (now - last.endTime < reopenWindowMs) {   // 30초 규칙 (시간은 설정에서 변경 가능)
                    dao.reopenSession(last.id);
                    // 이유를 아직 남기지 않은 세션이면 다시 묻도록 그 세션 id를 돌려준다
                    // (건너뛰기를 눌렀거나 직접 쓴 세션은 이미 답한 것이라 다시 묻지 않음)
                    post(cb, isUnanswered(last) ? last.id : NO_POPUP);
                    return;
                }
            }
            long id = dao.insertSession(new UsageSession(pkg, now));
            post(cb, id);
        });
    }

    /** 팝업에 아직 답하지 않은 세션인지: 이유도 메모도 없고 건너뛰기도 누르지 않음 */
    private static boolean isUnanswered(UsageSession s) {
        return s.reasonId == null && !s.skipped && (s.memo == null || s.memo.isEmpty());
    }

    /** 앱이 백그라운드로 갔을 때 */
    public void onAppClosed(String pkg, long now) {
        io.execute(() -> dao.closeOpenSessions(pkg, now));
    }

    /**
     * 이번 실행을 없던 것으로 한다 (팝업에 답하지 않고 앱을 나갔을 때, 일시정지를 눌렀을 때).
     * 방금 만들어진 세션이면 지우고, 전에 쓰던 세션을 이어 붙인 경우(30초 규칙)면
     * 그동안의 사용 시간을 잃지 않도록 지우지 않고 지금 시각으로 닫는다.
     *
     * @param openedAt onAppOpened에 넘겼던 시각
     */
    public void discardSession(long sessionId, String pkg, long openedAt, long now) {
        io.execute(() -> {
            if (dao.deleteSessionStartedAt(sessionId, openedAt) == 0) dao.closeOpenSessions(pkg, now);
        });
    }

    /** 팝업에서 이유를 고르고 확인을 눌렀을 때 (memo는 없으면 null) */
    public void saveReason(long sessionId, long reasonId, String memo) {
        io.execute(() -> dao.setReason(sessionId, reasonId, memo));
    }

    /** 팝업에서 메모만 쓰고 이유는 고르지 않았을 때 */
    public void saveMemoOnly(long sessionId, String memo) {
        io.execute(() -> dao.setReason(sessionId, null, memo));
    }

    /** 팝업에서 건너뛰기를 눌렀을 때 */
    public void skipReason(long sessionId) {
        io.execute(() -> dao.markSkipped(sessionId));
    }

    /** 팝업에서 일시정지를 눌렀을 때: 방금 만들어진 세션을 지운다 (이번 실행은 기록하지 않음) */
    public void deleteSession(long sessionId) {
        io.execute(() -> dao.deleteSession(sessionId));
    }

    /** 서비스가 (재)시작될 때 한 번: 비정상 종료로 열린 채 남은 세션 정리 */
    public void closeStaleSessions(long now) {
        io.execute(() -> dao.closeAllOpenSessions(now));
    }

    /** 팝업 대상 앱 목록 (서비스가 시작할 때·설정이 바뀔 때 다시 불러오기) */
    public void getPopupPackages(Callback<Set<String>> cb) {
        io.execute(() -> post(cb, new HashSet<>(dao.getPopupPackages())));
    }

    /** 팝업에 보여 줄 이유 목록 (서비스에서는 LiveData 대신 이걸 사용) */
    public void getReasons(Callback<List<Reason>> cb) {
        io.execute(() -> post(cb, dao.getReasons()));
    }

    // =====================================================================
    // 2) 설정 화면 (추적 앱 지정 · 이유 등록)
    // =====================================================================

    public LiveData<List<TrackedApp>> observeTrackedApps() {
        return dao.observeTrackedApps();
    }

    public void setTrackedApp(String pkg, String label, boolean popupEnabled) {
        io.execute(() -> dao.upsertTrackedApp(new TrackedApp(pkg, label, popupEnabled)));
    }

    public void removeTrackedApp(TrackedApp app) {
        io.execute(() -> dao.deleteTrackedApp(app));
    }

    public LiveData<List<Reason>> observeReasons() {
        return dao.observeReasons();
    }

    public void addReason(String label) {
        io.execute(() -> dao.insertReason(newReason(label)));
    }

    /** 새 이유: 맨 뒤 순서에, 아직 안 쓴 색으로 */
    private Reason newReason(String label) {
        Reason reason = new Reason(label, dao.nextReasonOrder());
        reason.color = ReasonPalette.nextUnused(dao.getAllReasons());
        return reason;
    }

    /** 이유를 추가하고 새 id를 돌려받는다 (팝업의 '직접 쓰기 → 선택지로 추가'에서 사용) */
    public void addReason(String label, Callback<Long> cb) {
        io.execute(() -> post(cb, dao.insertReason(newReason(label))));
    }

    public void updateReason(Reason reason) {
        io.execute(() -> dao.updateReason(reason));
    }

    /** 여러 이유를 한 번에 고친다 (순서 바꾸기) */
    public void updateReasons(List<Reason> reasons) {
        io.execute(() -> dao.updateReasons(reasons));
    }

    /** 숨긴 이유를 다시 보이게: 맨 뒤 순서로 돌아온다 */
    public void unhideReason(Reason reason) {
        io.execute(() -> {
            reason.hidden = false;
            reason.sortOrder = dao.nextReasonOrder();
            dao.updateReason(reason);
        });
    }

    public void deleteReason(Reason reason) {
        io.execute(() -> dao.deleteReason(reason));
    }

    // =====================================================================
    // 3) 대시보드 · 리포트
    // =====================================================================

    /** 기간 안의 기록과 이유 전체(숨긴 것 포함)를 한 번만 읽는다 (내보내기, 주간 리포트 알림용) */
    public void getSessionsWithReasons(long from, long to, Callback2<List<UsageSession>, List<Reason>> cb) {
        io.execute(() -> {
            List<UsageSession> sessions = dao.getSessions(from, to);
            List<Reason> reasons = dao.getAllReasons();
            main.post(() -> cb.onResult(sessions, reasons));
        });
    }

    /** 설정의 '기록 모두 지우기': 사용 기록만 지운다 (추적 앱과 이유 선택지는 남는다) */
    public void deleteAllSessions(Runnable done) {
        io.execute(() -> {
            dao.deleteAllSessions();
            main.post(done);
        });
    }

    public LiveData<List<UsageSession>> observeSessions(long from, long to) {
        return dao.observeSessions(from, to);
    }

    public LiveData<List<UsageTotal>> observeTotalsByReason(long from, long to) {
        return dao.observeTotalsByReason(from, to);
    }

    public LiveData<List<UsageTotal>> observeTotalsByAppAndReason(long from, long to) {
        return dao.observeTotalsByAppAndReason(from, to);
    }

    public LiveData<List<HourlyTotal>> observeHourlyByReason(long from, long to) {
        return dao.observeHourlyByReason(from, to);
    }
    // =====================================================================
    // 4) 개발용: 가짜 데이터 넣기 (대시보드 테스트용, 출시 전 삭제)
    // =====================================================================

    public void seedFakeSessions(long now) {
        io.execute(() -> {
            String[] apps = {"com.instagram.android", "com.google.android.youtube", "com.kakao.talk"};
            List<Reason> reasons = dao.getReasons();
            java.util.Random rnd = new java.util.Random(42);
            for (int i = 0; i < 30; i++) {
                long start = now - (long) (rnd.nextDouble() * 7 * 24 * 60 * 60 * 1000L); // 최근 7일
                UsageSession s = new UsageSession(apps[rnd.nextInt(apps.length)], start);
                s.durationMs = (1 + rnd.nextInt(40)) * 60_000L;                       // 1~40분
                s.endTime = start + s.durationMs;
                int pick = rnd.nextInt(reasons.size() + 1);                            // 가끔 미입력
                if (pick < reasons.size()) s.reasonId = reasons.get(pick).id; else s.skipped = true;
                dao.insertSession(s);
            }
        });
    }
}
