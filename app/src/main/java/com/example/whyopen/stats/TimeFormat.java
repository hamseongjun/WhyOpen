package com.example.whyopen.stats;

/** 화면에 보여 줄 시간·비율 문자열 만들기 */
public final class TimeFormat {

    private TimeFormat() { }

    /** 3_900_000 → "1시간 5분", 1_800_000 → "30분", 59_000 → "1분 미만" */
    public static String duration(long ms) {
        long minutes = ms / 60_000L;
        if (minutes < 1) return "1분 미만";
        long h = minutes / 60;
        long m = minutes % 60;
        if (h == 0) return m + "분";
        if (m == 0) return h + "시간";
        return h + "시간 " + m + "분";
    }

    /** 지난 기간 대비 변화: "▲ 25분", "▼ 1시간 10분", 1분 미만이면 "변화 없음" */
    public static String change(long nowMs, long beforeMs) {
        long diff = nowMs - beforeMs;
        if (Math.abs(diff) < 60_000L) return "변화 없음";
        return (diff > 0 ? "▲ " : "▼ ") + duration(Math.abs(diff));
    }

    /** part / total 을 반올림한 퍼센트 문자열. total이 0이면 "0%" */
    public static String percent(long part, long total) {
        if (total <= 0) return "0%";
        return Math.round(100.0 * part / total) + "%";
    }

    /** 0~23 → "0시", "23시" */
    public static String hour(int h) {
        return h + "시";
    }
}
