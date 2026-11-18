package com.example.whyopen.report;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDateTime;

/** 주간 리포트 알림 시각 계산 테스트 — Android Studio에서 클래스 이름 옆 ▶ 버튼으로 실행 */
public class WeeklyReportTest {

    private static final int SUNDAY = 7;
    private static final int NINE_PM = 21 * 60;

    @Test
    public void nextTrigger_이번_주_일요일_밤() {
        // 2026-11-18은 수요일 → 그 주 일요일은 11-22
        LocalDateTime now = LocalDateTime.of(2026, 11, 18, 10, 0);
        assertEquals(LocalDateTime.of(2026, 11, 22, 21, 0), WeeklyReport.nextTrigger(now, SUNDAY, NINE_PM));
    }

    @Test
    public void nextTrigger_당일_시각이_아직_안_됐으면_오늘() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 22, 20, 59);
        assertEquals(LocalDateTime.of(2026, 11, 22, 21, 0), WeeklyReport.nextTrigger(now, SUNDAY, NINE_PM));
    }

    @Test
    public void nextTrigger_당일_시각이_지났으면_다음_주() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 22, 21, 0);
        assertEquals(LocalDateTime.of(2026, 11, 29, 21, 0), WeeklyReport.nextTrigger(now, SUNDAY, NINE_PM));
    }
}
