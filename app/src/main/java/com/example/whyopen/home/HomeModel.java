package com.example.whyopen.home;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 홈 화면에 필요한 숫자를 사용 기록(UsageSession) 목록에서 뽑아내는 계산 모음.
 * Android 클래스를 쓰지 않아서 JUnit으로 바로 테스트할 수 있다.
 *
 * 기록 한 건은 이유에 따라 세 가지로 나뉜다.
 *  - 선택지를 고른 기록: reasonId가 있음
 *  - 직접 쓴 기록: reasonId는 없고 memo가 있음 → '직접 입력'으로 따로 센다
 *  - 이유 없는 기록: 둘 다 없음 (건너뛰었거나 답하지 않음)
 */
public final class HomeModel {

    private HomeModel() { }

    /** 이유 묶음의 키: 선택지는 reasonId 그대로, 나머지 둘은 아래 값 */
    public static final long KEY_NONE = -1L;   // 이유 없음
    public static final long KEY_MEMO = -2L;   // 직접 입력
    public static final String LABEL_NONE = "이유 없음";
    public static final String LABEL_MEMO = "직접 입력";
    /** 이유 이름과 패키지 이름을 한 줄로 이을 때 쓰는, 글에 나올 일이 없는 구분 글자 */
    private static final char COMBO_SEPARATOR = '\u0001';

    /** 이유 하나의 합계 */
    public static class Bucket {
        public long key;
        public String label;
        public long totalMs;
        public int count;
    }

    /** 오늘 하루 요약 */
    public static class Today {
        public long totalMs;                                 // 총 사용 시간
        public int count;                                    // 실행 횟수
        public List<Bucket> buckets = new ArrayList<>();     // 이유별 합계 (시간 많은 순, '이유 없음'은 맨 뒤)
        /** 오늘의 한 줄: 가장 오래 쓴 '이유 × 앱'. 이유는 선택지 이름이거나 직접 쓴 글. 이유를 남긴 기록이 없으면 null */
        public String topReasonLabel;
        public long topReasonKey = KEY_NONE;   // 색을 고르는 데 쓴다 (선택지면 reasonId, 직접 쓴 글이면 KEY_MEMO)
        public String topPackage;
        public long topMs;
        public List<UsageSession> unanswered = new ArrayList<>();   // 채울 수 있는 빈 기록 (최근 순)
    }

    public static boolean hasMemo(UsageSession s) {
        return s.memo != null && !s.memo.trim().isEmpty();
    }

    public static long keyOf(UsageSession s) {
        if (s.reasonId != null) return s.reasonId;
        return hasMemo(s) ? KEY_MEMO : KEY_NONE;
    }

    /**
     * 채울 수 있는 빈 기록인지: 끝난 기록이고, 이유도 메모도 없고,
     * '시간만 기록'하기로 한 앱(팝업을 꺼 둔 추적 앱)이 아닌 것.
     */
    public static boolean isFillable(UsageSession s, Map<String, TrackedApp> tracked) {
        if (s.endTime == null || keyOf(s) != KEY_NONE) return false;
        TrackedApp app = tracked.get(s.packageName);
        return app == null || app.popupEnabled;
    }

    /**
     * @param sessions 오늘의 기록 (최근 순)
     * @param reasons  이유 선택지 전체
     * @param tracked  추적 앱 (패키지 이름 → 추적 앱)
     */
    public static Today summarize(List<UsageSession> sessions, List<Reason> reasons,
                                  Map<String, TrackedApp> tracked) {
        Map<Long, String> labels = new HashMap<>();
        for (Reason r : reasons) labels.put(r.id, r.label);

        Today today = new Today();
        Map<Long, Bucket> buckets = new LinkedHashMap<>();
        Map<String, Long> combos = new LinkedHashMap<>();   // "이유 이름(또는 직접 쓴 글) + 구분 글자 + 패키지" → 사용 시간
        Map<String, Long> comboKeys = new HashMap<>();      // 같은 묶음의 이유 키

        for (UsageSession s : sessions) {
            today.totalMs += s.durationMs;
            today.count++;

            long key = keyOf(s);
            Bucket b = buckets.get(key);
            if (b == null) {
                b = new Bucket();
                b.key = key;
                b.label = labelOf(key, labels);
                buckets.put(key, b);
            }
            b.totalMs += s.durationMs;
            b.count++;

            if (key != KEY_NONE) {
                // 직접 쓴 기록은 쓴 글 자체를 이유 이름으로 본다
                String reason = key == KEY_MEMO ? s.memo.trim() : b.label;
                String combo = reason + COMBO_SEPARATOR + s.packageName;
                Long sum = combos.get(combo);
                combos.put(combo, (sum == null ? 0L : sum) + s.durationMs);
                comboKeys.put(combo, key);
            }
            if (isFillable(s, tracked)) today.unanswered.add(s);
        }

        today.buckets.addAll(buckets.values());
        Collections.sort(today.buckets, (a, b) -> {
            boolean aNone = a.key == KEY_NONE, bNone = b.key == KEY_NONE;
            if (aNone != bNone) return aNone ? 1 : -1;        // '이유 없음'은 항상 맨 뒤
            return Long.compare(b.totalMs, a.totalMs);
        });

        String best = null;
        long bestMs = -1L;
        for (Map.Entry<String, Long> e : combos.entrySet()) {
            if (e.getValue() > bestMs) {
                bestMs = e.getValue();
                best = e.getKey();
            }
        }
        if (best != null) {
            int cut = best.lastIndexOf(COMBO_SEPARATOR);
            today.topReasonLabel = best.substring(0, cut);
            today.topReasonKey = comboKeys.get(best);
            today.topPackage = best.substring(cut + 1);
            today.topMs = bestMs;
        }
        return today;
    }

    public static String labelOf(long key, Map<Long, String> labels) {
        if (key == KEY_NONE) return LABEL_NONE;
        if (key == KEY_MEMO) return LABEL_MEMO;
        String label = labels.get(key);
        return label != null ? label : LABEL_NONE;
    }
}
