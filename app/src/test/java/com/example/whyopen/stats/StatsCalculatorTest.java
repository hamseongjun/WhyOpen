package com.example.whyopen.stats;

import static org.junit.Assert.assertEquals;

import com.example.whyopen.data.HourlyTotal;
import com.example.whyopen.data.UsageTotal;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 통계 계산 테스트 — Android Studio에서 클래스 이름 옆 ▶ 버튼으로 실행 */
public class StatsCalculatorTest {

    private static final long MIN = 60_000L;

    private static UsageTotal row(String pkg, Long reasonId, String label, long minutes, int count) {
        UsageTotal t = new UsageTotal();
        t.packageName = pkg;
        t.reasonId = reasonId;
        t.label = label;
        t.totalMs = minutes * MIN;
        t.count = count;
        return t;
    }

    private static HourlyTotal hourly(int hour, Long reasonId, long minutes) {
        HourlyTotal h = new HourlyTotal();
        h.hour = hour;
        h.reasonId = reasonId;
        h.totalMs = minutes * MIN;
        h.count = 1;
        return h;
    }

    private final List<UsageTotal> week = Arrays.asList(
            row("youtube", 4L, "심심해서", 120, 6),
            row("youtube", 3L, "휴식", 30, 2),
            row("insta", 4L, "심심해서", 40, 8),
            row("kakao", 1L, "연락", 25, 10),
            row("insta", null, null, 15, 3));

    @Test
    public void summary_totals() {
        StatsCalculator.Summary s = StatsCalculator.summarize(week);
        assertEquals(230 * MIN, s.totalMs);
        assertEquals(29, s.count);
        assertEquals(26, s.answeredCount);   // 미입력 3회 제외
    }

    @Test
    public void byReason_merges_apps_and_puts_noReason_last() {
        List<StatsCalculator.ReasonStat> r = StatsCalculator.byReason(week);
        assertEquals(4, r.size());
        assertEquals("심심해서", r.get(0).label);
        assertEquals(160 * MIN, r.get(0).totalMs);   // 유튜브 120 + 인스타 40
        assertEquals(14, r.get(0).count);
        assertEquals("미입력", r.get(3).label);
        assertEquals(StatsCalculator.NO_REASON, r.get(3).key);
    }

    @Test
    public void byApp_sorted_with_reason_breakdown() {
        List<StatsCalculator.AppStat> apps = StatsCalculator.byApp(week);
        assertEquals("youtube", apps.get(0).packageName);
        assertEquals(150 * MIN, apps.get(0).totalMs);
        assertEquals("심심해서", apps.get(0).byReason.get(0).label);
        assertEquals("insta", apps.get(1).packageName);
        assertEquals("미입력", apps.get(1).byReason.get(1).label);   // 미입력은 앱 안에서도 맨 뒤
    }

    @Test
    public void topCombos_excludes_noReason() {
        List<UsageTotal> top = StatsCalculator.topCombos(week, 2, false);
        assertEquals(2, top.size());
        assertEquals("youtube", top.get(0).packageName);
        assertEquals("insta", top.get(1).packageName);
        assertEquals(Long.valueOf(4L), top.get(1).reasonId);
    }

    @Test
    public void compare_includes_reasons_only_in_previous_period() {
        List<UsageTotal> before = Arrays.asList(
                row("youtube", 4L, "심심해서", 100, 5),
                row("study", 2L, "공부·정보", 60, 3));
        List<StatsCalculator.ReasonChange> c = StatsCalculator.compare(
                StatsCalculator.byReason(week), StatsCalculator.byReason(before));
        assertEquals(5, c.size());
        assertEquals("심심해서", c.get(0).label);
        assertEquals(160 * MIN, c.get(0).nowMs);
        assertEquals(100 * MIN, c.get(0).beforeMs);
        StatsCalculator.ReasonChange study = c.get(c.size() - 1);   // 이번 기간 0분 → 맨 뒤쪽
        assertEquals("공부·정보", study.label);
        assertEquals(0, study.nowMs);
    }

    @Test
    public void hourly_and_peak() {
        List<HourlyTotal> h = Arrays.asList(
                hourly(23, 4L, 50), hourly(23, null, 10), hourly(9, 1L, 30), hourly(24, 1L, 999));
        Map<Long, long[]> m = StatsCalculator.hourlyByReason(h);
        assertEquals(50 * MIN, m.get(4L)[23]);
        assertEquals(10 * MIN, m.get(StatsCalculator.NO_REASON)[23]);
        assertEquals(30 * MIN, m.get(1L)[9]);
        assertEquals(23, StatsCalculator.peakHour(h));                    // 잘못된 시(24)는 무시
        assertEquals(-1, StatsCalculator.peakHour(Collections.emptyList()));
    }

    @Test
    public void time_format() {
        assertEquals("1분 미만", TimeFormat.duration(59_000));
        assertEquals("30분", TimeFormat.duration(30 * MIN));
        assertEquals("2시간", TimeFormat.duration(120 * MIN));
        assertEquals("1시간 5분", TimeFormat.duration(65 * MIN));
        assertEquals("▲ 25분", TimeFormat.change(85 * MIN, 60 * MIN));
        assertEquals("▼ 1시간 10분", TimeFormat.change(0, 70 * MIN));
        assertEquals("변화 없음", TimeFormat.change(MIN, 30_000));
        assertEquals("33%", TimeFormat.percent(1, 3));
        assertEquals("0%", TimeFormat.percent(0, 0));
    }

    @Test
    public void insight_summary_mentions_key_numbers() {
        String text = StatsCalculator.buildInsightSummary(
                week, Collections.emptyList(), Arrays.asList(hourly(23, 4L, 50)), pkg -> pkg.toUpperCase());
        org.junit.Assert.assertTrue(text.contains("총 사용 시간: 3시간 50분"));
        org.junit.Assert.assertTrue(text.contains("YOUTUBE × 심심해서: 2시간"));
        org.junit.Assert.assertTrue(text.contains("가장 많이 쓴 시간대: 23시"));
    }
}
