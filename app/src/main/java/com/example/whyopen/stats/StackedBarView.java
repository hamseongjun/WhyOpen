package com.example.whyopen.stats;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 가로 누적 막대 하나. 이유별 비율을 색 구간으로 보여 준다.
 * fill: 막대가 차지할 길이 비율 (0~1). 앱 목록에서 '가장 오래 쓴 앱 = 1'로 두면
 * 막대 길이로 앱 간 사용 시간을, 색 구간으로 그 앱의 이유 비율을 함께 보여 줄 수 있다.
 */
public class StackedBarView extends View {

    public static class Segment {
        public final float value;
        public final int color;

        public Segment(float value, int color) {
            this.value = value;
            this.color = color;
        }
    }

    private final List<Segment> segments = new ArrayList<>();
    private float fill = 1f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private int trackColor = 0xFFEEF1F6;

    public StackedBarView(Context context) {
        super(context);
    }

    public StackedBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setSegments(List<Segment> list) {
        setSegments(list, 1f);
    }

    public void setSegments(List<Segment> list, float fill) {
        segments.clear();
        segments.addAll(list);
        this.fill = Math.max(0f, Math.min(1f, fill));
        invalidate();
    }

    public void setTrackColor(int color) {
        trackColor = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = getPaddingLeft();
        float top = getPaddingTop();
        float right = getWidth() - getPaddingRight();
        float bottom = getHeight() - getPaddingBottom();
        float width = right - left;
        float height = bottom - top;
        if (width <= 0 || height <= 0) return;
        float radius = height / 2f;

        // 배경 트랙
        rect.set(left, top, right, bottom);
        paint.setColor(trackColor);
        canvas.drawRoundRect(rect, radius, radius, paint);

        float total = 0f;
        for (Segment s : segments) total += Math.max(0f, s.value);
        if (total <= 0f || fill <= 0f) return;

        // 채워질 부분만 둥근 모양으로 잘라서 그 안에 색 구간을 그림
        float filled = Math.max(height, width * fill);   // 아주 짧아도 점 하나는 보이게
        rect.set(left, top, left + filled, bottom);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(clip);
        float x = left;
        for (Segment s : segments) {
            if (s.value <= 0f) continue;
            float w = filled * (s.value / total);
            paint.setColor(s.color);
            canvas.drawRect(x, top, x + w, bottom, paint);
            x += w;
        }
        canvas.restore();
    }
}
