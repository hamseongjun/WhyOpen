package com.example.whyopen.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageSession;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 홈 화면 계산 테스트 — Android Studio에서 클래스 이름 옆 ▶ 버튼으로 실행 */
public class HomeModelTest {

    private static final long MIN = 60_000L;
    private static long nextId = 1;

    private static Reason reason(long id, String label) {
        Reason r = new Reason(label, (int) id);
        r.id = id;
        return r;
    }

    private static UsageSession session(String pkg, Long reasonId, String memo, long minutes, boolean ended) {
        UsageSession s = new UsageSession(pkg, 1_000_000L);
        s.id = nextId++;
        s.reasonId = reasonId;
        s.memo = memo;
        s.durationMs = minutes * MIN;
        s.endTime = ended ? s.startTime + s.durationMs : null;
        return s;
    }

    private static final List<Reason> REASONS = Arrays.asList(reason(1, "심심해서"), reason(2, "휴식"));

    private static Map<String, TrackedApp> tracked() {
        Map<String, TrackedApp> map = new HashMap<>();
        map.put("insta", new TrackedApp("insta", "인스타그램", true));
        map.put("kakao", new TrackedApp("kakao", "카카오톡", false));   // 시간만 기록
        return map;
    }

    @Test
    public void summarize_합계와_이유별_순서() {
        List<UsageSession> sessions = Arrays.asList(
                session("insta", 1L, null, 30, true),
                session("insta", 1L, null, 42, true),
                session("youtube", 2L, null, 41, true),
                session("insta", null, "과제 자료", 10, true),     // 직접 입력
                session("insta", null, null, 100, true));          // 이유 없음: 시간이 가장 길어도 맨 뒤

        HomeModel.Today today = HomeModel.summarize(sessions, REASONS, tracked());

        assertEquals(223 * MIN, today.totalMs);
        assertEquals(5, today.count);
        assertEquals(4, today.buckets.size());
        assertEquals("심심해서", today.buckets.get(0).label);
        assertEquals(72 * MIN, today.buckets.get(0).totalMs);
        assertEquals("휴식", today.buckets.get(1).label);
        assertEquals(HomeModel.KEY_MEMO, today.buckets.get(2).key);
        assertEquals(HomeModel.KEY_NONE, today.buckets.get(3).key);
    }

    @Test
    public void summarize_오늘의_한_줄은_가장_오래_쓴_이유와_앱() {
        List<UsageSession> sessions = Arrays.asList(
                session("insta", 1L, null, 30, true),
                session("insta", 1L, null, 42, true),
                session("youtube", 2L, null, 60, true),
                session("insta", null, null, 500, true));   // 이유 없는 기록은 한 줄에 쓰지 않는다

        HomeModel.Today today = HomeModel.summarize(sessions, REASONS, tracked());

        assertEquals("심심해서", today.topReasonLabel);
        assertEquals(1L, today.topReasonKey);
        assertEquals("insta", today.topPackage);
        assertEquals(72 * MIN, today.topMs);
    }

    @Test
    public void summarize_직접_쓴_이유도_오늘의_한_줄이_될_수_있다() {
        List<UsageSession> sessions = Arrays.asList(
                session("insta", 1L, null, 30, true),
                session("chrome", null, "과제 자료 찾기", 25, true),
                session("chrome", null, "과제 자료 찾기", 20, true));

        HomeModel.Today today = HomeModel.summarize(sessions, REASONS, tracked());

        assertEquals("과제 자료 찾기", today.topReasonLabel);
        assertEquals(HomeModel.KEY_MEMO, today.topReasonKey);
        assertEquals("chrome", today.topPackage);
        assertEquals(45 * MIN, today.topMs);
    }

    @Test
    public void summarize_이유를_남긴_기록이_없으면_한_줄도_없음() {
        HomeModel.Today today = HomeModel.summarize(
                Collections.singletonList(session("insta", null, null, 5, true)), REASONS, tracked());
        assertNull(today.topPackage);
    }

    @Test
    public void summarize_채울_수_있는_빈_기록만_센다() {
        List<UsageSession> sessions = Arrays.asList(
                session("insta", null, null, 2, true),       // 채울 수 있음
                session("insta", null, "  ", 2, true),       // 빈 메모는 이유 없음으로 본다 → 채울 수 있음
                session("insta", null, null, 0, false),      // 사용 중 → 제외
                session("insta", 1L, null, 3, true),         // 이유 있음 → 제외
                session("insta", null, "메모", 3, true),      // 직접 입력 → 제외
                session("kakao", null, null, 4, true),       // 시간만 기록하는 앱 → 제외
                session("gone", null, null, 4, true));       // 추적에서 뺀 앱의 옛 기록 → 채울 수 있음

        HomeModel.Today today = HomeModel.summarize(sessions, REASONS, tracked());

        assertEquals(3, today.unanswered.size());
    }
}
