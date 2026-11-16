package com.example.whyopen.stats;

import com.example.whyopen.data.Reason;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 이유마다 고정 색을 정해 준다. 대시보드·리포트의 모든 차트에서 같은 이유는 같은 색.
 * 이유 목록(sortOrder 순)에서의 순서로 팔레트 색을 배정하고, 미입력은 회색.
 */
public final class ReasonColors {

    private static final int[] PALETTE = {
            0xFFFF6B4A, // 코랄
            0xFF3A4F7A, // 남색
            0xFF2FA37A, // 초록
            0xFFF5B83D, // 노랑
            0xFF4A90D9, // 파랑
            0xFF8E6CC9, // 보라
            0xFF2BB3B1, // 청록
            0xFFE07BB0  // 분홍
    };
    public static final int NO_REASON_COLOR = 0xFFB8C0CC;

    private final Map<Long, Integer> colors = new HashMap<>();

    public ReasonColors(List<Reason> reasons) {
        int i = 0;
        for (Reason r : reasons) {
            colors.put(r.id, PALETTE[i % PALETTE.length]);
            i++;
        }
    }

    /** key: reasonId 또는 StatsCalculator.NO_REASON */
    public int colorOf(long key) {
        if (key == StatsCalculator.NO_REASON) return NO_REASON_COLOR;
        Integer c = colors.get(key);
        return c != null ? c : NO_REASON_COLOR;
    }
}
