package com.example.whyopen.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 통계 기간 계산 (기기 시간대 기준, epoch millis).
 * - 오늘:        startOfDay(0) ~ endOfToday()
 * - 최근 7일:    startOfDay(6) ~ endOfToday()   (오늘 포함 7일)
 * - 그 전 7일:   startOfDay(13) ~ startOfDay(6) - 1
 * 끝을 '지금'이 아니라 '오늘 끝'으로 잡아서, 화면을 켜 둔 동안 새로 생긴 기록도 바로 반영된다.
 */
public final class TimeRanges {

    private TimeRanges() { }

    /** daysAgo일 전 0시 (0 = 오늘 0시, -1 = 내일 0시) */
    public static long startOfDay(int daysAgo) {
        return LocalDate.now()
                .minusDays(daysAgo)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();
    }

    /** 오늘 23:59:59.999 */
    public static long endOfToday() {
        return startOfDay(-1) - 1;
    }

    /** 기간 표시용: "11/9 ~ 11/15", 하루면 "11/15" */
    public static String label(long from, long to) {
        LocalDate a = Instant.ofEpochMilli(from).atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate b = Instant.ofEpochMilli(to).atZone(ZoneId.systemDefault()).toLocalDate();
        String left = a.getMonthValue() + "/" + a.getDayOfMonth();
        if (a.equals(b)) return left;
        return left + " ~ " + b.getMonthValue() + "/" + b.getDayOfMonth();
    }
}
