package com.example.whyopen.stats;

import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.whyopen.R;

import java.util.ArrayList;
import java.util.List;

/** 대시보드·리포트가 함께 쓰는 화면 도우미 */
public final class StatsViews {

    private StatsViews() { }

    /**
     * 색 점 + 이름 + 오른쪽 값/보조 문구 한 줄 (item_stat_row.xml).
     * sub가 null이면 보조 문구는 숨김.
     */
    public static View addRow(LayoutInflater inflater, ViewGroup parent,
                              int color, String label, String value, String sub) {
        View row = inflater.inflate(R.layout.item_stat_row, parent, false);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        row.findViewById(R.id.rowDot).setBackground(dot);
        ((TextView) row.findViewById(R.id.rowLabel)).setText(label);
        ((TextView) row.findViewById(R.id.rowValue)).setText(value);
        TextView subView = row.findViewById(R.id.rowSub);
        if (sub == null) {
            subView.setVisibility(View.GONE);
        } else {
            subView.setText(sub);
        }
        parent.addView(row);
        return row;
    }

    /** 이유 통계 → 막대 구간 */
    public static List<StackedBarView.Segment> segmentsOf(List<StatsCalculator.ReasonStat> stats,
                                                         ReasonColors colors) {
        List<StackedBarView.Segment> list = new ArrayList<>();
        for (StatsCalculator.ReasonStat r : stats) {
            list.add(new StackedBarView.Segment(r.totalMs, colors.colorOf(r.key)));
        }
        return list;
    }

    /** "● 연락  ● 휴식 …" 처럼 점에만 색을 입힌 범례 문구 */
    public static CharSequence legend(List<StatsCalculator.ReasonStat> stats, ReasonColors colors) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (StatsCalculator.ReasonStat r : stats) {
            if (sb.length() > 0) sb.append("   ");
            int start = sb.length();
            sb.append("●");
            sb.setSpan(new ForegroundColorSpan(colors.colorOf(r.key)), start, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(" ").append(r.label);
        }
        return sb;
    }

    /**
     * 상태바·내비게이션 바 영역만큼 root에 여백을 준다.
     * (targetSdk 35 이상이면 Android 15 기기에서 화면이 상태바 밑까지 그려지기 때문)
     */
    public static void applySystemBarPadding(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }
}
