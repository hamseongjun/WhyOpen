package com.example.whyopen;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 앱 설정값을 한곳에 모아 둔 창구 (SharedPreferences).
 * 팝업·감지 서비스는 값을 여기서만 읽는다.
 * → 나중에 설정 화면을 만들 때는 이 클래스의 set 메서드만 부르면 된다.
 */
public final class AppPrefs {

    private static final String FILE = "whyopen_prefs";

    // ---------- 기본값 ----------
    /** 일시정지 시간(분) 기본값 */
    public static final int DEFAULT_PAUSE_MINUTES = 30;
    /** 같은 실행으로 이어 볼 시간(초) 기본값 */
    public static final int DEFAULT_REOPEN_SECONDS = 30;
    /** 팝업에 보여 줄 이유 선택지 최대 개수 */
    public static final int MAX_REASONS = 6;
    /** 직접 쓰기 최대 글자 수 */
    public static final int MAX_MEMO_LENGTH = 30;

    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_RECORDING = "recording_enabled";
    private static final String KEY_PAUSE_MINUTES = "pause_minutes";
    private static final String KEY_PAUSE_UNTIL = "pause_until";
    private static final String KEY_REOPEN_SECONDS = "reopen_seconds";
    private static final String KEY_SHOW_COUNT = "notification_show_count";
    private static final String KEY_WEEKLY_ENABLED = "weekly_report_enabled";
    private static final String KEY_WEEKLY_DAY = "weekly_report_day";
    private static final String KEY_WEEKLY_MINUTES = "weekly_report_minutes";
    private static final String KEY_LAST_ALIVE = "service_last_alive";
    private static final String KEY_ASKED_NOTIFICATION = "asked_notification_permission";

    private AppPrefs() { }

    private static SharedPreferences sp(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // ---------- 온보딩 ----------
    public static boolean isOnboardingDone(Context context) {
        return sp(context).getBoolean(KEY_ONBOARDING_DONE, false);
    }

    public static void setOnboardingDone(Context context, boolean done) {
        sp(context).edit().putBoolean(KEY_ONBOARDING_DONE, done).apply();
    }

    // ---------- 기록 켜기 ----------
    /**
     * 기록 전체를 켜고 끄는 스위치. 끄면 다시 켤 때까지 감지·팝업·사용 시간 기록을 모두 멈춘다.
     * (일시정지는 정해진 시간이 지나면 저절로 다시 시작되는 점이 다르다)
     */
    public static boolean isRecordingEnabled(Context context) {
        return sp(context).getBoolean(KEY_RECORDING, true);
    }

    public static void setRecordingEnabled(Context context, boolean enabled) {
        sp(context).edit().putBoolean(KEY_RECORDING, enabled).apply();
    }

    // ---------- 일시정지 ----------
    /** 일시정지 버튼을 눌렀을 때 멈출 시간(분). 설정 화면에서 바꿀 값 */
    public static int getPauseMinutes(Context context) {
        return sp(context).getInt(KEY_PAUSE_MINUTES, DEFAULT_PAUSE_MINUTES);
    }

    public static void setPauseMinutes(Context context, int minutes) {
        sp(context).edit().putInt(KEY_PAUSE_MINUTES, minutes).apply();
    }

    /** 이 시각(ms)까지 일시정지. 0이면 일시정지 아님 */
    public static long getPauseUntil(Context context) {
        return sp(context).getLong(KEY_PAUSE_UNTIL, 0L);
    }

    public static void setPauseUntil(Context context, long untilMillis) {
        sp(context).edit().putLong(KEY_PAUSE_UNTIL, untilMillis).apply();
    }

    public static boolean isPaused(Context context, long now) {
        return now < getPauseUntil(context);
    }

    // ---------- 같은 실행으로 이어 보기 ----------
    /** 앱을 나갔다가 이 시간(초) 안에 돌아오면 같은 실행으로 본다. 설정 화면에서 바꿀 값 (0~180) */
    public static int getReopenSeconds(Context context) {
        return sp(context).getInt(KEY_REOPEN_SECONDS, DEFAULT_REOPEN_SECONDS);
    }

    public static void setReopenSeconds(Context context, int seconds) {
        sp(context).edit().putInt(KEY_REOPEN_SECONDS, seconds).apply();
    }

    // ---------- 상주 알림 ----------
    /** 상주 알림에 오늘 기록 수를 보일지. 설정 화면에서 바꿀 값 */
    public static boolean isShowCountInNotification(Context context) {
        return sp(context).getBoolean(KEY_SHOW_COUNT, true);
    }

    public static void setShowCountInNotification(Context context, boolean show) {
        sp(context).edit().putBoolean(KEY_SHOW_COUNT, show).apply();
    }

    // ---------- 주간 리포트 알림 ----------
    /** 주간 리포트 알림을 보낼지. 기본은 켬 */
    public static boolean isWeeklyReportEnabled(Context context) {
        return sp(context).getBoolean(KEY_WEEKLY_ENABLED, true);
    }

    public static void setWeeklyReportEnabled(Context context, boolean enabled) {
        sp(context).edit().putBoolean(KEY_WEEKLY_ENABLED, enabled).apply();
    }

    /** 알림 요일: 1(월) ~ 7(일). 기본은 일요일 */
    public static int getWeeklyReportDay(Context context) {
        return sp(context).getInt(KEY_WEEKLY_DAY, 7);
    }

    /** 알림 시각: 0시부터 센 분. 기본은 오후 9시 */
    public static int getWeeklyReportMinutes(Context context) {
        return sp(context).getInt(KEY_WEEKLY_MINUTES, 21 * 60);
    }

    public static void setWeeklyReportTime(Context context, int dayOfWeek, int minuteOfDay) {
        sp(context).edit().putInt(KEY_WEEKLY_DAY, dayOfWeek).putInt(KEY_WEEKLY_MINUTES, minuteOfDay).apply();
    }

    // ---------- 서비스 내부용 ----------
    /** 서비스가 마지막으로 살아 있던 시각. 비정상 종료된 세션을 이 시각으로 닫는 데 쓴다 */
    public static long getLastAlive(Context context) {
        return sp(context).getLong(KEY_LAST_ALIVE, 0L);
    }

    public static void setLastAlive(Context context, long millis) {
        sp(context).edit().putLong(KEY_LAST_ALIVE, millis).apply();
    }

    /** 알림 권한을 한 번이라도 물어봤는지 (두 번째부터는 설정 화면으로 보냄) */
    public static boolean hasAskedNotification(Context context) {
        return sp(context).getBoolean(KEY_ASKED_NOTIFICATION, false);
    }

    public static void setAskedNotification(Context context) {
        sp(context).edit().putBoolean(KEY_ASKED_NOTIFICATION, true).apply();
    }
}
