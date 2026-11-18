package com.example.whyopen.stats;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.home.HomeModel;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 통계 탭에 필요한 숫자를 사용 기록(UsageSession) 목록에서 뽑아내는 계산 모음.
 * Android 클래스를 쓰지 않아서 JUnit으로 바로 테스트할 수 있다.
 * 이유의 키는 홈과 같다: 선택지는 reasonId, 직접 입력은 KEY_MEMO, 이유 없음은 KEY_NONE.
 */
public final class StatsModel {

    private StatsModel() { }

    /** 시간대 칸에 기록이 없음을 뜻하는 값 */
    public static final long NO_DATA = Long.MIN_VALUE;

    // ---------------------------------------------------------------------
    // 이유별 · 앱별 합계
    // ---------------------------------------------------------------------

    /** 한 이유 안에서 앱 하나가 차지한 시간, 또는 한 앱 안에서 이유 하나가 차지한 시간 */
    public static class Part {
        public long key;        // 이유 키 (앱별 보기에서)
        public String name;     // 이유 이름, 패키지 이름, 또는 직접 쓴 글
        public long ms;
        public int count;
    }

    public static class ReasonStat {
        public long key;
        public String label;
        public long totalMs;
        public int count;
        public List<Part> apps = new ArrayList<>();      // 이 이유로 연 앱들 (시간 많은 순, name = 패키지 이름)
        public List<Part> texts = new ArrayList<>();     // '직접 입력'일 때만: 직접 쓴 글별 합계 (시간 많은 순)
    }

    public static class AppStat {
        public String packageName;
        public long totalMs;
        public int count;
        public List<Part> reasons = new ArrayList<>();   // 이 앱을 연 이유들 (시간 많은 순, '이유 없음'은 맨 뒤)
        public List<Part> memos = new ArrayList<>();     // 이 앱을 켜며 직접 쓴 글별 합계 (시간 많은 순)
    }

    public static class Summary {
        public long totalMs;
        public int count;
        public List<ReasonStat> reasons = new ArrayList<>();   // 시간 많은 순, '이유 없음'은 맨 뒤
        public List<AppStat> apps = new ArrayList<>();         // 시간 많은 순
    }

    /** @param sessions 기간 안의 기록 (최근 순) */
    public static Summary summarize(List<UsageSession> sessions, List<Reason> reasons) {
        Map<Long, String> labels = new HashMap<>();
        for (Reason r : reasons) labels.put(r.id, r.label);

        Summary summary = new Summary();
        Map<Long, ReasonStat> byReason = new LinkedHashMap<>();
        Map<String, AppStat> byApp = new LinkedHashMap<>();
        Map<String, Part> reasonApp = new HashMap<>();   // "이유키|패키지" → 이유 안의 앱 몫
        Map<String, Part> appReason = new HashMap<>();   // "패키지|이유키" → 앱 안의 이유 몫

        for (UsageSession s : sessions) {
            long key = HomeModel.keyOf(s);
            String label = HomeModel.labelOf(key, labels);
            summary.totalMs += s.durationMs;
            summary.count++;

            ReasonStat rs = byReason.get(key);
            if (rs == null) {
                rs = new ReasonStat();
                rs.key = key;
                rs.label = label;
                byReason.put(key, rs);
            }
            rs.totalMs += s.durationMs;
            rs.count++;
            Part inReason = reasonApp.get(key + "|" + s.packageName);
            if (inReason == null) {
                inReason = new Part();
                inReason.key = key;
                inReason.name = s.packageName;
                reasonApp.put(key + "|" + s.packageName, inReason);
                rs.apps.add(inReason);
            }
            inReason.ms += s.durationMs;
            inReason.count++;
            if (key == HomeModel.KEY_MEMO) addText(rs.texts, s.memo.trim(), s.durationMs);

            AppStat as = byApp.get(s.packageName);
            if (as == null) {
                as = new AppStat();
                as.packageName = s.packageName;
                byApp.put(s.packageName, as);
            }
            as.totalMs += s.durationMs;
            as.count++;
            Part inApp = appReason.get(s.packageName + "|" + key);
            if (inApp == null) {
                inApp = new Part();
                inApp.key = key;
                inApp.name = label;
                appReason.put(s.packageName + "|" + key, inApp);
                as.reasons.add(inApp);
            }
            inApp.ms += s.durationMs;
            inApp.count++;
            if (key == HomeModel.KEY_MEMO) addText(as.memos, s.memo.trim(), s.durationMs);
        }

        summary.reasons.addAll(byReason.values());
        Collections.sort(summary.reasons, (a, b) -> compareNoneLast(a.key, a.totalMs, b.key, b.totalMs));
        for (ReasonStat rs : summary.reasons) {
            Collections.sort(rs.apps, (a, b) -> Long.compare(b.ms, a.ms));
            Collections.sort(rs.texts, (a, b) -> Long.compare(b.ms, a.ms));
        }
        summary.apps.addAll(byApp.values());
        Collections.sort(summary.apps, (a, b) -> Long.compare(b.totalMs, a.totalMs));
        for (AppStat as : summary.apps) {
            Collections.sort(as.reasons, (a, b) -> compareNoneLast(a.key, a.ms, b.key, b.ms));
            Collections.sort(as.memos, (a, b) -> Long.compare(b.ms, a.ms));
        }
        return summary;
    }

    /** 직접 쓴 글별 합계에 한 건을 더한다 (같은 글은 한 줄로 모은다) */
    private static void addText(List<Part> texts, String text, long ms) {
        for (Part p : texts) {
            if (p.name.equals(text)) {
                p.ms += ms;
                p.count++;
                return;
            }
        }
        Part p = new Part();
        p.key = HomeModel.KEY_MEMO;
        p.name = text;
        p.ms = ms;
        p.count = 1;
        texts.add(p);
    }

    /** 시간 많은 순으로 놓되 '이유 없음'은 항상 맨 뒤 */
    private static int compareNoneLast(long keyA, long msA, long keyB, long msB) {
        boolean aNone = keyA == HomeModel.KEY_NONE, bNone = keyB == HomeModel.KEY_NONE;
        if (aNone != bNone) return aNone ? 1 : -1;
        return Long.compare(msB, msA);
    }

    // ---------------------------------------------------------------------
    // 지난 기간과 비교
    // ---------------------------------------------------------------------

    public static class Change {
        public long key;
        public String label;
        public long diffMs;   // 지금 - 지난 기간 (양수면 늘어남)
    }

    /** 이유별 사용 시간 변화. 변화가 큰 순, 1분 미만의 변화는 뺀다 */
    public static List<Change> changes(Summary now, Summary before) {
        Map<Long, Change> map = new LinkedHashMap<>();
        for (ReasonStat rs : now.reasons) {
            Change c = new Change();
            c.key = rs.key;
            c.label = rs.label;
            c.diffMs = rs.totalMs;
            map.put(rs.key, c);
        }
        for (ReasonStat rs : before.reasons) {
            Change c = map.get(rs.key);
            if (c == null) {
                c = new Change();
                c.key = rs.key;
                c.label = rs.label;
                map.put(rs.key, c);
            }
            c.diffMs -= rs.totalMs;
        }
        List<Change> list = new ArrayList<>();
        for (Change c : map.values()) {
            if (Math.abs(c.diffMs) >= 60_000L) list.add(c);
        }
        Collections.sort(list, (a, b) -> Long.compare(Math.abs(b.diffMs), Math.abs(a.diffMs)));
        return list;
    }

    // ---------------------------------------------------------------------
    // 시간대별: 날짜(줄) × 24시간(칸)
    // ---------------------------------------------------------------------

    public static class HourGrid {
        public int rows;
        public long[][] totalMs;   // [줄][시] 그 칸의 총 사용 시간
        public long[][] topKey;    // [줄][시] 그 칸에서 가장 오래 쓴 이유의 키, 기록이 없으면 NO_DATA
    }

    /**
     * 기록을 시(時) 단위로 쪼개 칸에 담는다. 한 번 사용이 두 시간대에 걸치면 나눠 담는다.
     *
     * @param firstDay 첫 줄에 해당하는 날짜
     * @param days     줄 수 (하루 보기는 1, 한 주 보기는 7)
     */
    public static HourGrid hourGrid(List<UsageSession> sessions, LocalDate firstDay, int days, ZoneId zone) {
        HourGrid grid = new HourGrid();
        grid.rows = days;
        grid.totalMs = new long[days][24];
        grid.topKey = new long[days][24];
        List<Map<Long, Long>> perCell = new ArrayList<>();   // 칸마다 이유별 시간
        for (int i = 0; i < days * 24; i++) perCell.add(new HashMap<>());

        for (UsageSession s : sessions) {
            if (s.durationMs <= 0) continue;
            long key = HomeModel.keyOf(s);
            long cursor = s.startTime;
            long end = s.startTime + s.durationMs;
            while (cursor < end) {
                ZonedDateTime at = Instant.ofEpochMilli(cursor).atZone(zone);
                long nextHour = at.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli();
                long chunk = Math.min(end, nextHour) - cursor;
                int row = (int) ChronoUnit.DAYS.between(firstDay, at.toLocalDate());
                if (row >= 0 && row < days) {
                    int hour = at.getHour();
                    grid.totalMs[row][hour] += chunk;
                    Map<Long, Long> cell = perCell.get(row * 24 + hour);
                    Long sum = cell.get(key);
                    cell.put(key, (sum == null ? 0L : sum) + chunk);
                }
                cursor += chunk;
            }
        }

        for (int row = 0; row < days; row++) {
            for (int hour = 0; hour < 24; hour++) {
                grid.topKey[row][hour] = topKey(perCell.get(row * 24 + hour));
            }
        }
        return grid;
    }

    // ---------------------------------------------------------------------
    // 월별 캘린더: 날짜별 합계
    // ---------------------------------------------------------------------

    public static class DayStat {
        public long totalMs;
        public long topKey = NO_DATA;   // 그날 가장 오래 쓴 이유
    }

    /** 기록을 시작한 날짜별로 묶는다 */
    public static Map<LocalDate, DayStat> byDay(List<UsageSession> sessions, ZoneId zone) {
        Map<LocalDate, DayStat> days = new HashMap<>();
        Map<LocalDate, Map<Long, Long>> perDay = new HashMap<>();
        for (UsageSession s : sessions) {
            LocalDate date = Instant.ofEpochMilli(s.startTime).atZone(zone).toLocalDate();
            DayStat stat = days.get(date);
            if (stat == null) {
                stat = new DayStat();
                days.put(date, stat);
                perDay.put(date, new HashMap<>());
            }
            stat.totalMs += s.durationMs;
            Map<Long, Long> reasons = perDay.get(date);
            long key = HomeModel.keyOf(s);
            Long sum = reasons.get(key);
            reasons.put(key, (sum == null ? 0L : sum) + s.durationMs);
        }
        for (Map.Entry<LocalDate, DayStat> e : days.entrySet()) {
            e.getValue().topKey = topKey(perDay.get(e.getKey()));
        }
        return days;
    }

    /**
     * 가장 오래 쓴 이유의 키. 이유를 남긴 기록이 하나라도 있으면 '이유 없음'보다 그쪽을 고른다.
     * (이유 없는 기록이 많다고 칸이 전부 회색이 되면 볼 게 없으므로)
     */
    private static long topKey(Map<Long, Long> msByKey) {
        long best = NO_DATA;
        long bestMs = -1L;
        for (Map.Entry<Long, Long> e : msByKey.entrySet()) {
            if (e.getKey() == HomeModel.KEY_NONE) continue;
            if (e.getValue() > bestMs) {
                bestMs = e.getValue();
                best = e.getKey();
            }
        }
        if (best == NO_DATA && msByKey.containsKey(HomeModel.KEY_NONE)) return HomeModel.KEY_NONE;
        return best;
    }
}
