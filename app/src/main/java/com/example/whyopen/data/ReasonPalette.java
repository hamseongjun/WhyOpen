package com.example.whyopen.data;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 이유 선택지에 쓸 수 있는 색 8가지. 이유마다 하나씩 고정해서 홈·통계의 모든 그림에서 같은 색으로 보인다 */
public final class ReasonPalette {

    private ReasonPalette() { }

    public static final int[] COLORS = {
            0xFFFF6B4A, // 코랄
            0xFF3A4F7A, // 남색
            0xFF2FA37A, // 초록
            0xFFF5B83D, // 노랑
            0xFF4A90D9, // 파랑
            0xFF8E6CC9, // 보라
            0xFF2BB3B1, // 청록
            0xFF9C6B4E  // 갈색
    };

    /** 아직 아무 이유도 쓰지 않은 색 중 첫 번째. 다 쓰였으면 개수에 맞춰 돌아가며 고른다 */
    public static int nextUnused(List<Reason> existing) {
        Set<Integer> used = new HashSet<>();
        for (Reason r : existing) used.add(r.color);
        for (int color : COLORS) {
            if (!used.contains(color)) return color;
        }
        return COLORS[existing.size() % COLORS.length];
    }
}
