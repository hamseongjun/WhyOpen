package com.example.whyopen.stats;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 0~23시 세로 누적 막대 24개. 막대 높이 = 그 시간대 사용 시간, 색 = 이유.
 * setData에는 길이 24인 리스트(시간별 Segment 목록)를 넘긴다.
 */
public class HourlyChartView extends View {

    private final List<List<StackedBarView.Segment>> hours = new ArrayList<>();

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public HourlyChartView(Context context) {
        super(context);
        init();
    }

    public HourlyChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        textPaint.setColor(0xFF8A94A8);
        textPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics()));
        textPaint.setTextAlign(Paint.Align.CENTER);
        linePaint.setColor(0xFFE3E8F0);
        linePaint.setStrokeWidth(dp(1));
    }

    public void setData(List<List<StackedBarView.Segment>> perHour) {
        hours.clear();
        hours.addAll(perHour);
        invalidate();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        float top = getPaddingTop();
        float labelArea = textPaint.getTextSize() + dp(8);
        float baseline = getHeight() - getPaddingBottom() - labelArea;   // 막대 바닥선
        float chartHeight = baseline - top;
        float slot = (right - left) / 24f;
        if (slot <= 0 || chartHeight <= 0) return;

        // 가장 높은 시간대 기준으로 높이 맞춤
        float max = 0f;
        for (List<StackedBarView.Segment> h : hours) {
            float sum = 0f;
            for (StackedBarView.Segment s : h) sum += Math.max(0f, s.value);
            max = Math.max(max, sum);
        }

        canvas.drawLine(left, baseline, right, baseline, linePaint);

        float barWidth = slot * 0.62f;
        if (max > 0f) {
            for (int i = 0; i < hours.size() && i < 24; i++) {
                float x = left + i * slot + (slot - barWidth) / 2f;
                float y = baseline;
                for (StackedBarView.Segment s : hours.get(i)) {
                    if (s.value <= 0f) continue;
                    float h = chartHeight * (s.value / max);
                    barPaint.setColor(s.color);
                    canvas.drawRect(x, y - h, x + barWidth, y, barPaint);
                    y -= h;
                }
            }
        }

        // 아래 시간 눈금: 0, 6, 12, 18시
        float textY = baseline + dp(4) + textPaint.getTextSize();
        for (int h = 0; h < 24; h += 6) {
            canvas.drawText(h + "시", left + h * slot + slot / 2f, textY, textPaint);
        }
    }
}
