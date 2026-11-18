package com.example.whyopen.report;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import com.example.whyopen.AppPrefs;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/**
 * 주간 리포트 알림의 예약을 맡는다.
 * 설정에서 정한 요일·시각에 시스템이 WeeklyReportReceiver를 깨우도록 알람을 걸어 둔다.
 * 알람은 한 번 울리면 사라지므로, 울릴 때마다 다음 주 것을 다시 건다.
 */
public final class WeeklyReport {

    private WeeklyReport() { }

    /** 지금 설정대로 다음 알림을 예약한다. 알림을 꺼 뒀으면 예약을 지운다. 여러 번 불러도 괜찮다 */
    public static void schedule(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        PendingIntent intent = PendingIntent.getBroadcast(context, 0,
                new Intent(context, WeeklyReportReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!AppPrefs.isWeeklyReportEnabled(context)) {
            alarms.cancel(intent);
            return;
        }
        long at = nextTrigger(LocalDateTime.now(), AppPrefs.getWeeklyReportDay(context),
                AppPrefs.getWeeklyReportMinutes(context))
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        // 정확한 시각 알람은 따로 허락이 필요해서, 몇 분 늦을 수 있는 일반 알람을 쓴다
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
    }

    /**
     * 다음에 알릴 때를 구한다.
     *
     * @param dayOfWeek   1(월) ~ 7(일)
     * @param minuteOfDay 0시부터 센 분 (오후 9시면 21 * 60)
     */
    public static LocalDateTime nextTrigger(LocalDateTime now, int dayOfWeek, int minuteOfDay) {
        LocalDateTime candidate = now.toLocalDate()
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.of(dayOfWeek)))
                .atTime(minuteOfDay / 60, minuteOfDay % 60);
        // 오늘이 그 요일인데 시각이 이미 지났으면 다음 주로
        if (!candidate.isAfter(now)) candidate = candidate.plusWeeks(1);
        return candidate;
    }
}
