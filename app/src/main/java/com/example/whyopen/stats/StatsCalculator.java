package com.example.whyopen.stats;

import com.example.whyopen.data.HourlyTotal;
import com.example.whyopen.data.UsageTotal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * DB에서 받은 '앱 × 이유' 합계(UsageTotal)를 화면에 필요한 모양으로 다시 묶는 계산 모음.
 * Android 클래스를 쓰지 않아서 JUnit으로 바로 테스트할 수 있다.
 */
public final class StatsCalculator {

    private StatsCalculator() { }

    /** reasonId가 null(미입력·건너뜀)인 기록을 묶을 때 쓰는 키 */
    public static final long NO_REASON = -1L;
    public static final String NO_REASON_LABEL = "미입력";

    public static long keyOf(Long reasonId) {
        return reasonId == null ? NO_REASON : reasonId;
    }

    // ------------------------------------------------------------------
    // 결과 모양
    // ------------------------------------------------------------------

    /** 기간 전체 요약 */
    public static class Summary {
        public long totalMs;       // 총 사용 시간
        public int count;          // 실행 횟수 (세션 수)
        public int answeredCount;  // 이유가 입력된 세션 수
    }

    /** 이유 하나의 합계 */
    public static class ReasonStat {
        public long key;           // reasonId 또는 NO_REASON
        public String label;
        public long totalMs;
        public int count;
    }

    /** 앱 하나의 합계 + 이유별 내역 */
    public static class AppStat {
        public String packageName;
        public long totalMs;
        public int count;
        public List<ReasonStat> byReason = new ArrayList<>();   // 시간 많은 순
    }

    /** 이유 하나의 이번 기간 vs 지난 기간 */
    public static class ReasonChange {
        public long key;
        public String label;
        public long nowMs;
        public long beforeMs;
    }

    // ------------------------------------------------------------------
    // 계산
    // ------------------------------------------------------------------

    public static Summary summarize(List<UsageTotal> rows) {
        Summary s = new Summary();
        for (UsageTotal r : rows) {
            s.totalMs += r.totalMs;
            s.count += r.count;
            if (r.reasonId != null) s.answeredCount += r.count;
        }
        return s;
    }

    /** 이유별 합계 (앱 구분 없이), 시간 많은 순 */
    public static List<ReasonStat> byReason(List<UsageTotal> rows) {
        Map<Long, ReasonStat> map = new LinkedHashMap<>();
        for (UsageTotal r : rows) {
            long key = keyOf(r.reasonId);
            ReasonStat st = map.get(key);
            if (st == null) {
                st = new ReasonStat();
                st.key = key;
                st.label = labelOf(r.reasonId, r.label);
                map.put(key, st);
            }
            st.totalMs += r.totalMs;
            st.count += r.count;
        }
        List<ReasonStat> list = new ArrayList<>(map.values());
        sortReasons(list);
        return list;
    }

    /** 앱별 합계 + 앱마다 이유별 내역, 시간 많은 순 */
    public static List<AppStat> byApp(List<UsageTotal> rows) {
        Map<String, AppStat> map = new LinkedHashMap<>();
        for (UsageTotal r : rows) {
            AppStat app = map.get(r.packageName);
            if (app == null) {
                app = new AppStat();
                app.packageName = r.packageName;
                map.put(r.packageName, app);
            }
            app.totalMs += r.totalMs;
            app.count += r.count;

            ReasonStat st = new ReasonStat();
            st.key = keyOf(r.reasonId);
            st.label = labelOf(r.reasonId, r.label);
            st.totalMs = r.totalMs;
            st.count = r.count;
            app.byReason.add(st);   // 쿼리가 앱×이유로 묶어 오므로 같은 이유가 두 번 오지 않음
        }
        List<AppStat> list = new ArrayList<>(map.values());
        for (AppStat a : list) sortReasons(a.byReason);
        Collections.sort(list, (a, b) -> Long.compare(b.totalMs, a.totalMs));
        return list;
    }

    /** 오래 쓴 '앱 × 이유' 조합 상위 n개. includeNoReason=false면 미입력은 제외 */
    public static List<UsageTotal> topCombos(List<UsageTotal> rows, int n, boolean includeNoReason) {
        List<UsageTotal> list = new ArrayList<>();
        for (UsageTotal r : rows) {
            if (includeNoReason || r.reasonId != null) list.add(r);
        }
        Collections.sort(list, (a, b) -> Long.compare(b.totalMs, a.totalMs));
        return list.size() > n ? new ArrayList<>(list.subList(0, n)) : list;
    }

    /** 이유별 이번 기간 vs 지난 기간. 한쪽에만 있는 이유도 포함, 이번 기간 시간 많은 순 */
    public static List<ReasonChange> compare(List<ReasonStat> now, List<ReasonStat> before) {
        Map<Long, ReasonChange> map = new LinkedHashMap<>();
        for (ReasonStat r : now) {
            ReasonChange c = new ReasonChange();
            c.key = r.key;
            c.label = r.label;
            c.nowMs = r.totalMs;
            map.put(r.key, c);
        }
        for (ReasonStat r : before) {
            ReasonChange c = map.get(r.key);
            if (c == null) {
                c = new ReasonChange();
                c.key = r.key;
                c.label = r.label;
                map.put(r.key, c);
            }
            c.beforeMs = r.totalMs;
        }
        List<ReasonChange> list = new ArrayList<>(map.values());
        Collections.sort(list, (a, b) -> {
            int byNow = Long.compare(b.nowMs, a.nowMs);
            return byNow != 0 ? byNow : Long.compare(b.beforeMs, a.beforeMs);
        });
        return list;
    }

    /** 시간대별 결과를 이유 키 → 길이 24 배열(시간별 ms)로 */
    public static Map<Long, long[]> hourlyByReason(List<HourlyTotal> rows) {
        Map<Long, long[]> map = new LinkedHashMap<>();
        for (HourlyTotal r : rows) {
            if (r.hour < 0 || r.hour > 23) continue;
            long key = keyOf(r.reasonId);
            long[] arr = map.get(key);
            if (arr == null) {
                arr = new long[24];
                map.put(key, arr);
            }
            arr[r.hour] += r.totalMs;
        }
        return map;
    }

    /** 가장 많이 쓴 시간대 (0~23). 기록이 없으면 -1 */
    public static int peakHour(List<HourlyTotal> rows) {
        long[] sum = new long[24];
        for (HourlyTotal r : rows) {
            if (r.hour >= 0 && r.hour <= 23) sum[r.hour] += r.totalMs;
        }
        int best = -1;
        long bestMs = 0;
        for (int h = 0; h < 24; h++) {
            if (sum[h] > bestMs) {
                bestMs = sum[h];
                best = h;
            }
        }
        return best;
    }

    /**
     * AI 인사이트(FR6)에 보낼 통계 요약 문장.
     * 원본 기록이 아니라 합계만 담는다 (비기능 요구사항: AI엔 통계 요약만).
     * appLabel: 패키지명 → 앱 이름 변환 (화면에서는 AppLabels::label 전달)
     */
    public static String buildInsightSummary(List<UsageTotal> nowRows, List<UsageTotal> beforeRows,
                                             List<HourlyTotal> hourly, Function<String, String> appLabel) {
        Summary s = summarize(nowRows);
        Summary prev = summarize(beforeRows);
        StringBuilder sb = new StringBuilder();
        sb.append("[최근 7일 스마트폰 사용 요약]\n");
        sb.append("총 사용 시간: ").append(TimeFormat.duration(s.totalMs))
          .append(" (그 전 7일: ").append(TimeFormat.duration(prev.totalMs)).append(")\n");
        sb.append("실행 횟수: ").append(s.count).append("회, 이유 입력률: ")
          .append(TimeFormat.percent(s.answeredCount, s.count)).append("\n");

        sb.append("이유별 사용 시간 (지난 7일 대비):\n");
        for (ReasonChange c : compare(byReason(nowRows), byReason(beforeRows))) {
            sb.append("- ").append(c.label).append(": ").append(TimeFormat.duration(c.nowMs))
              .append(" (").append(TimeFormat.change(c.nowMs, c.beforeMs)).append(")\n");
        }

        List<UsageTotal> combos = topCombos(nowRows, 3, false);
        if (!combos.isEmpty()) {
            sb.append("오래 쓴 앱×이유 조합:\n");
            for (UsageTotal r : combos) {
                sb.append("- ").append(appLabel.apply(r.packageName)).append(" × ").append(r.label)
                  .append(": ").append(TimeFormat.duration(r.totalMs)).append(", ").append(r.count).append("회\n");
            }
        }

        int peak = peakHour(hourly);
        if (peak >= 0) sb.append("가장 많이 쓴 시간대: ").append(TimeFormat.hour(peak)).append("\n");
        return sb.toString();
    }

    // ------------------------------------------------------------------

    private static String labelOf(Long reasonId, String label) {
        if (reasonId == null || label == null) return NO_REASON_LABEL;
        return label;
    }

    /** 시간 많은 순, 단 '미입력'은 항상 맨 뒤 */
    private static void sortReasons(List<ReasonStat> list) {
        Collections.sort(list, (a, b) -> {
            boolean aNone = a.key == NO_REASON, bNone = b.key == NO_REASON;
            if (aNone != bNone) return aNone ? 1 : -1;
            return Long.compare(b.totalMs, a.totalMs);
        });
    }
}
