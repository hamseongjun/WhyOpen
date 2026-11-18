package com.example.whyopen.report;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import com.example.whyopen.MainActivity;
import com.example.whyopen.R;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.stats.StatsModel;
import com.example.whyopen.stats.TimeFormat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 주간 리포트 알림을 보낸다. 예약한 시각에 시스템이 깨워 준다.
 * 오늘까지의 7일과 그 전 7일을 비교해 한 줄로 알려 주고, 누르면 통계 탭이 열린다.
 */
public class WeeklyReportReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID = "weekly_report";
    private static final int NOTIFICATION_ID = 2;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        WeeklyReport.schedule(app);   // 다음 주 것을 미리 걸어 둔다

        // DB를 읽는 동안 시스템이 이 수신기를 끝내지 않도록 붙잡아 둔다
        final PendingResult pending = goAsync();
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        final long weekStart = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli();
        long from = today.minusDays(13).atStartOfDay(zone).toInstant().toEpochMilli();
        long to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;

        UsageRepository.getInstance(app).getSessionsWithReasons(from, to, (sessions, reasons) -> {
            try {
                List<UsageSession> current = new ArrayList<>();
                List<UsageSession> previous = new ArrayList<>();
                for (UsageSession s : sessions) {
                    if (s.startTime >= weekStart) current.add(s);
                    else previous.add(s);
                }
                StatsModel.Summary now = StatsModel.summarize(current, reasons);
                StatsModel.Summary before = StatsModel.summarize(previous, reasons);
                if (now.count > 0) notify(app, now, before);   // 이번 주 기록이 없으면 알리지 않는다
            } finally {
                pending.finish();
            }
        });
    }

    private void notify(Context context, StatsModel.Summary now, StatsModel.Summary before) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.weekly_channel_name), NotificationManager.IMPORTANCE_DEFAULT);
        manager.createNotificationChannel(channel);

        String total = TimeFormat.duration(now.totalMs);
        String text;
        long diff = now.totalMs - before.totalMs;
        if (before.count == 0) {
            text = context.getString(R.string.weekly_text_first, total);
        } else if (Math.abs(diff) < 60_000L) {
            text = context.getString(R.string.weekly_text_same, total);
        } else {
            text = context.getString(diff < 0 ? R.string.weekly_text_less : R.string.weekly_text_more,
                    total, TimeFormat.duration(Math.abs(diff)));
        }

        // 누르면 통계 탭으로
        PendingIntent open = PendingIntent.getActivity(context, 2,
                new Intent(context, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_OPEN_STATS, true)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_whyopen)
                .setContentTitle(context.getString(R.string.weekly_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        manager.notify(NOTIFICATION_ID, notification);
    }
}
