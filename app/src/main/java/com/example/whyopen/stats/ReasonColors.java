package com.example.whyopen.stats;

import com.example.whyopen.data.Reason;
import com.example.whyopen.home.HomeModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 이유마다 고정 색을 정해 준다. 홈·통계의 모든 그림에서 같은 이유는 같은 색.
 * 이유 목록(sortOrder 순)에서의 순서로 팔레트 색을 배정하고, 이유 없음은 회색, 직접 입력은 분홍.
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
    /** 직접 입력 기록의 색. 선택지는 최대 6개라 팔레트의 마지막 색(분홍)과 겹치지 않는다 */
    public static final int MEMO_COLOR = 0xFFE07BB0;

    private final Map<Long, Integer> colors = new HashMap<>();

    public ReasonColors(List<Reason> reasons) {
        int i = 0;
        for (Reason r : reasons) {
            colors.put(r.id, PALETTE[i % PALETTE.length]);
            i++;
        }
    }

    /** key: reasonId, HomeModel.KEY_MEMO(직접 입력), HomeModel.KEY_NONE(이유 없음) */
    public int colorOf(long key) {
        if (key == HomeModel.KEY_MEMO) return MEMO_COLOR;
        if (key == HomeModel.KEY_NONE) return NO_REASON_COLOR;
        Integer c = colors.get(key);
        return c != null ? c : NO_REASON_COLOR;
    }
}
