package com.example.whyopen.stats;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

/**
 * 시간대별 보기의 그림. 가로는 0시~23시.
 *  - 줄이 하나(하루 보기): 시간마다 막대 하나. 높이는 그 시간에 쓴 양(최대 60분), 색은 가장 오래 쓴 이유
 *  - 줄이 여럿(한 주 보기): 날짜 × 시간 칸. 칸의 색은 그 시간에 가장 오래 쓴 이유
 */
public class HourGridView extends View {

    private static final int TRACK_COLOR = 0xFFEEF1F6;
    private static final int LABEL_COLOR = 0xFF5C657A;
    private static final long HOUR_MS = 3_600_000L;

    private StatsModel.HourGrid grid;
    private String[] rowLabels = new String[0];
    private ReasonColors colors;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;

    public HourGridView(Context context) {
        this(context, null);
    }

    public HourGridView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        text.setColor(LABEL_COLOR);
        text.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics()));
    }

    /** @param rowLabels 줄마다 왼쪽에 적을 글자 (하루 보기면 빈 배열) */
    public void setData(StatsModel.HourGrid grid, String[] rowLabels, ReasonColors colors) {
        this.grid = grid;
        this.rowLabels = rowLabels;
        this.colors = colors;
        requestLayout();
        invalidate();
    }

    private boolean single() {
        return grid == null || grid.rows <= 1;
    }

    private float chartHeight() {
        if (grid == null) return 0;
        if (single()) return 72 * density;                          // 막대가 설 높이
        return grid.rows * 18 * density + (grid.rows - 1) * 3 * density;   // 칸 18dp + 간격 3dp
    }

    private float axisHeight() {
        return 20 * density;   // 아래쪽 시각 글자 자리
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, (int) Math.ceil(chartHeight() + axisHeight()));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (grid == null || colors == null) return;

        float labelWidth = single() ? 0 : 26 * density;   // 요일 글자 자리
        float gap = 2 * density;
        float cellWidth = (getWidth() - labelWidth - gap * 23) / 24f;
        if (cellWidth <= 0) return;
        float chartHeight = chartHeight();
        float radius = 3 * density;

        if (single()) {
            for (int hour = 0; hour < 24; hour++) {
                float left = hour * (cellWidth + gap);
                // 바탕
                rect.set(left, 0, left + cellWidth, chartHeight);
                paint.setColor(TRACK_COLOR);
                canvas.drawRoundRect(rect, radius, radius, paint);
                // 쓴 만큼 아래에서부터 채운다
                long ms = grid.totalMs[0][hour];
                if (ms <= 0 || grid.topKey[0][hour] == StatsModel.NO_DATA) continue;
                float ratio = Math.min(1f, (float) ms / HOUR_MS);
                float height = Math.max(4 * density, chartHeight * ratio);   // 아주 짧아도 보이게
                rect.set(left, chartHeight - height, left + cellWidth, chartHeight);
                paint.setColor(colors.colorOf(grid.topKey[0][hour]));
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        } else {
            float cellHeight = 18 * density;
            float rowGap = 3 * density;
            for (int row = 0; row < grid.rows; row++) {
                float top = row * (cellHeight + rowGap);
                if (row < rowLabels.length) {
                    text.setTextAlign(Paint.Align.LEFT);
                    canvas.drawText(rowLabels[row], 0, top + cellHeight / 2 - (text.descent() + text.ascent()) / 2, text);
                }
                for (int hour = 0; hour < 24; hour++) {
                    float left = labelWidth + hour * (cellWidth + gap);
                    rect.set(left, top, left + cellWidth, top + cellHeight);
                    long key = grid.topKey[row][hour];
                    paint.setColor(key == StatsModel.NO_DATA ? TRACK_COLOR : colors.colorOf(key));
                    canvas.drawRoundRect(rect, radius, radius, paint);
                }
            }
        }

        // 아래쪽 시각: 0시, 6시, 12시, 18시
        text.setTextAlign(Paint.Align.LEFT);
        float baseline = chartHeight + axisHeight() - 4 * density;
        for (int hour = 0; hour < 24; hour += 6) {
            float left = labelWidth + hour * (cellWidth + gap);
            canvas.drawText(hour + "시", left, baseline, text);
        }
    }
}
