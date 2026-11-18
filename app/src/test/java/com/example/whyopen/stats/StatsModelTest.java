package com.example.whyopen.stats;

import static org.junit.Assert.assertEquals;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.home.HomeModel;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 통계 계산 테스트 — Android Studio에서 클래스 이름 옆 ▶ 버튼으로 실행 */
public class StatsModelTest {

    private static final long MIN = 60_000L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 18);

    private static Reason reason(long id, String label) {
        Reason r = new Reason(label, (int) id);
        r.id = id;
        return r;
    }

    private static final List<Reason> REASONS = Arrays.asList(reason(1, "심심해서"), reason(2, "휴식"));

    /** day의 hour시 minute분에 시작해 minutes분 동안 쓴 기록 */
    private static UsageSession session(String pkg, Long reasonId, String memo,
                                        LocalDate day, int hour, int minute, long minutes) {
        long start = day.atTime(hour, minute).atZone(ZONE).toInstant().toEpochMilli();
        UsageSession s = new UsageSession(pkg, start);
        s.reasonId = reasonId;
        s.memo = memo;
        s.durationMs = minutes * MIN;
        s.endTime = start + s.durationMs;
        return s;
    }

    @Test
    public void summarize_이유별_합계와_그_이유로_연_앱() {
        StatsModel.Summary summary = StatsModel.summarize(Arrays.asList(
                session("insta", 1L, null, DAY, 9, 0, 30),
                session("youtube", 1L, null, DAY, 10, 0, 50),
                session("insta", 2L, null, DAY, 11, 0, 20),
                session("insta", null, null, DAY, 12, 0, 200)), REASONS);

        assertEquals(300 * MIN, summary.totalMs);
        assertEquals(4, summary.count);
        // 심심해서(80분) → 휴식(20분) → 이유 없음(200분이지만 맨 뒤)
        assertEquals("심심해서", summary.reasons.get(0).label);
        assertEquals(2, summary.reasons.get(0).count);
        assertEquals("youtube", summary.reasons.get(0).apps.get(0).name);
        assertEquals(50 * MIN, summary.reasons.get(0).apps.get(0).ms);
        assertEquals(HomeModel.KEY_NONE, summary.reasons.get(2).key);
    }

    @Test
    public void summarize_앱별_이유_비율과_직접_쓴_글() {
        StatsModel.Summary summary = StatsModel.summarize(Arrays.asList(
                session("insta", 1L, null, DAY, 9, 0, 30),
                session("insta", null, "과제 자료", DAY, 10, 0, 10),
                session("insta", null, "과제 자료", DAY, 11, 0, 5),      // 같은 글은 한 줄로 모은다
                session("youtube", 2L, null, DAY, 12, 0, 100)), REASONS);

        assertEquals("youtube", summary.apps.get(0).packageName);     // 시간 많은 순
        StatsModel.AppStat insta = summary.apps.get(1);
        assertEquals(45 * MIN, insta.totalMs);
        assertEquals("심심해서", insta.reasons.get(0).name);
        assertEquals(HomeModel.KEY_MEMO, insta.reasons.get(1).key);
        assertEquals(15 * MIN, insta.reasons.get(1).ms);
        assertEquals(1, insta.memos.size());
        assertEquals("과제 자료", insta.memos.get(0).name);
        assertEquals(15 * MIN, insta.memos.get(0).ms);
        assertEquals(2, insta.memos.get(0).count);
    }

    @Test
    public void summarize_직접_입력은_쓴_글별로_나눠_볼_수_있다() {
        StatsModel.Summary summary = StatsModel.summarize(Arrays.asList(
                session("insta", null, "과제 자료", DAY, 9, 0, 10),
                session("chrome", null, "뉴스 확인", DAY, 10, 0, 30),
                session("chrome", null, "과제 자료", DAY, 11, 0, 5)), REASONS);

        StatsModel.ReasonStat memo = summary.reasons.get(0);
        assertEquals(HomeModel.KEY_MEMO, memo.key);
        assertEquals(2, memo.texts.size());
        assertEquals("뉴스 확인", memo.texts.get(0).name);        // 시간 많은 순
        assertEquals(30 * MIN, memo.texts.get(0).ms);
        assertEquals("과제 자료", memo.texts.get(1).name);
        assertEquals(15 * MIN, memo.texts.get(1).ms);
        assertEquals(2, memo.texts.get(1).count);
    }

    @Test
    public void changes_변화가_큰_순서이고_1분_미만은_뺀다() {
        StatsModel.Summary now = StatsModel.summarize(Arrays.asList(
                session("insta", 1L, null, DAY, 9, 0, 30),
                session("insta", 2L, null, DAY, 10, 0, 40)), REASONS);
        StatsModel.Summary before = StatsModel.summarize(Arrays.asList(
                session("insta", 1L, null, DAY.minusDays(7), 9, 0, 90),
                session("insta", 2L, null, DAY.minusDays(7), 10, 0, 40)), REASONS);

        List<StatsModel.Change> changes = StatsModel.changes(now, before);

        assertEquals(1, changes.size());                 // 휴식은 변화가 없어 빠진다
        assertEquals("심심해서", changes.get(0).label);
        assertEquals(-60 * MIN, changes.get(0).diffMs);
    }

    @Test
    public void hourGrid_두_시간대에_걸친_기록은_나눠_담는다() {
        // 9시 50분부터 30분 → 9시에 10분, 10시에 20분
        StatsModel.HourGrid grid = StatsModel.hourGrid(
                Collections.singletonList(session("insta", 1L, null, DAY, 9, 50, 30)), DAY, 1, ZONE);

        assertEquals(10 * MIN, grid.totalMs[0][9]);
        assertEquals(20 * MIN, grid.totalMs[0][10]);
        assertEquals(1L, grid.topKey[0][9]);
        assertEquals(StatsModel.NO_DATA, grid.topKey[0][11]);
    }

    @Test
    public void hourGrid_한_주는_날짜마다_줄이_다르고_이유를_남긴_쪽을_고른다() {
        LocalDate first = DAY.minusDays(6);
        StatsModel.HourGrid grid = StatsModel.hourGrid(Arrays.asList(
                session("insta", 2L, null, first, 8, 0, 10),
                session("insta", null, null, DAY, 21, 0, 40),        // 이유 없음이 더 길어도
                session("insta", 1L, null, DAY, 21, 40, 5)), first, 7, ZONE);   // 이유를 남긴 쪽이 칸의 색

        assertEquals(2L, grid.topKey[0][8]);
        assertEquals(45 * MIN, grid.totalMs[6][21]);
        assertEquals(1L, grid.topKey[6][21]);
    }

    @Test
    public void byDay_날짜별_합계와_가장_오래_쓴_이유() {
        Map<LocalDate, StatsModel.DayStat> days = StatsModel.byDay(Arrays.asList(
                session("insta", 1L, null, DAY, 9, 0, 30),
                session("insta", 2L, null, DAY, 10, 0, 50),
                session("insta", null, null, DAY.minusDays(1), 10, 0, 15)), ZONE);

        assertEquals(80 * MIN, days.get(DAY).totalMs);
        assertEquals(2L, days.get(DAY).topKey);
        assertEquals(HomeModel.KEY_NONE, days.get(DAY.minusDays(1)).topKey);   // 이유 없는 기록뿐이면 '이유 없음'
        assertEquals(2, days.size());
    }
}
