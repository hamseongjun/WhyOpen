package com.example.whyopen.setup;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;

import com.example.whyopen.R;

import java.util.HashMap;
import java.util.Map;

/** 최근 7일 동안 앱별로 얼마나 썼는지 (시스템의 사용 기록 기준). 추적 앱·앱 추가 화면에서 쓴다 */
public final class AppUsage {

    private static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;

    private AppUsage() { }

    /** 패키지 이름 → 최근 7일 사용 시간(ms). 사용 정보 접근 권한이 없으면 빈 결과. 시간이 걸리므로 백그라운드에서 부를 것 */
    public static Map<String, Long> recent(Context context) {
        Map<String, Long> usage = new HashMap<>();
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return usage;
        long now = System.currentTimeMillis();
        Map<String, UsageStats> stats = usm.queryAndAggregateUsageStats(now - WEEK_MS, now);
        if (stats == null) return usage;
        for (Map.Entry<String, UsageStats> e : stats.entrySet()) {
            usage.put(e.getKey(), e.getValue().getTotalTimeInForeground());
        }
        return usage;
    }

    /** "최근 7일 3시간 12분", "최근 7일 40분", "최근 7일 사용 기록 없음" */
    public static String format(Context context, long ms) {
        long minutes = ms / 60000;
        if (minutes <= 0) return context.getString(R.string.tracked_usage_none);
        long h = minutes / 60;
        long m = minutes % 60;
        if (h > 0) return context.getString(R.string.tracked_usage_hm, h, m);
        return context.getString(R.string.tracked_usage_m, m);
    }
}
