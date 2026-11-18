package com.example.whyopen.stats;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.ReasonPalette;
import com.example.whyopen.home.HomeModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 이유마다 고정 색을 알려 준다. 홈·통계의 모든 그림에서 같은 이유는 같은 색.
 * 이유에 정해 둔 색(Reason.color)을 쓰고, 이유 없음은 회색, 직접 입력은 분홍.
 */
public final class ReasonColors {

    public static final int NO_REASON_COLOR = 0xFFB8C0CC;
    /** 직접 입력 기록의 색. 이유 선택지에 쓰는 8가지 색과 겹치지 않는다 */
    public static final int MEMO_COLOR = 0xFFE07BB0;

    private final Map<Long, Integer> colors = new HashMap<>();

    public ReasonColors(List<Reason> reasons) {
        int i = 0;
        for (Reason r : reasons) {
            // 색을 아직 정하지 않은 이유(0)는 순서대로 배정한다
            colors.put(r.id, r.color != 0 ? r.color : ReasonPalette.COLORS[i % ReasonPalette.COLORS.length]);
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
