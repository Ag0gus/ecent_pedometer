package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import ru.shagometr.app.R;

/**
 * Поминутный (и не только) линейный график с масштабированием и сдвигом.
 *
 * Положительные значения соединяются плавной линией. Нулевые и отсутствующие
 * значения разрывают линию: в этот интервал шагов не было. В увеличенном
 * состоянии показывается только видимая часть ряда, а Y-ось пересчитывается
 * по максимуму видимых значений.
 */
public class LineChartView extends ZoomableChartView {
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LineChartView(Context context) {
        super(context);
        init();
    }

    public LineChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LineChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        int accent = ContextCompat.getColor(getContext(), R.color.accent);
        linePaint.setColor(accent);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2.4f));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        dotPaint.setColor(accent);
        dotPaint.setStyle(Paint.Style.FILL);
        haloPaint.setColor(ContextCompat.getColor(getContext(), R.color.card_bg));
        haloPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        labelPaint.setTextSize(sp(11));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        maxPaint.setColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        maxPaint.setTextSize(sp(11));
        maxPaint.setTextAlign(Paint.Align.LEFT);
        baselinePaint.setColor(ContextCompat.getColor(getContext(), R.color.outline_soft));
        baselinePaint.setStrokeWidth(dp(1));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0 || values.isEmpty()) {
            return;
        }
        float left = plotLeft();
        float right = plotRight();
        float top = plotTop();
        float bottom = plotBottom();
        if (bottom <= top) {
            return;
        }
        canvas.drawLine(left, bottom, right, bottom, baselinePaint);

        int start = viewport.getStartIndex();
        int count = viewport.getVisibleCount();
        if (count <= 0) {
            return;
        }
        long max = maxVisibleValue();
        drawHeader(canvas, maxPaint);

        float slot = (right - left) / count;
        float maxHeight = bottom - top;
        int selected = viewport.getSelectedIndex();
        boolean selectedVisible = selected >= start && selected < start + count;
        if (selectedVisible) {
            float sx = xFor(selected - start, left, slot);
            canvas.drawLine(sx, top, sx, bottom, guidePaint);
        }

        int index = 0;
        while (index < count) {
            while (index < count && values.get(start + index) <= 0) {
                index++;
            }
            int segmentStart = index;
            while (index < count && values.get(start + index) > 0) {
                index++;
            }
            int segmentEnd = index - 1;
            if (segmentStart > segmentEnd || max <= 0) {
                continue;
            }
            if (segmentStart == segmentEnd) {
                float cx = xFor(segmentStart, left, slot);
                float cy = yFor(values.get(start + segmentStart), max, bottom, maxHeight);
                canvas.drawCircle(cx, cy, dp(2.1f), dotPaint);
                continue;
            }
            Path path = new Path();
            float sx = xFor(segmentStart, left, slot);
            float sy = yFor(values.get(start + segmentStart), max, bottom, maxHeight);
            path.moveTo(sx, sy);
            for (int i = segmentStart; i < segmentEnd; i++) {
                int prev = Math.max(segmentStart, i - 1);
                int next = Math.min(segmentEnd, i + 2);
                float x1 = xFor(i, left, slot);
                float x2 = xFor(i + 1, left, slot);
                float xa = xFor(prev, left, slot);
                float xb = xFor(next, left, slot);
                float y1 = yFor(values.get(start + i), max, bottom, maxHeight);
                float y2 = yFor(values.get(start + i + 1), max, bottom, maxHeight);
                float ya = yFor(values.get(start + prev), max, bottom, maxHeight);
                float yb = yFor(values.get(start + next), max, bottom, maxHeight);
                // Сглаживание Catmull-Rom → кубические Безье. Контрольные точки не выходят
                // за пределы области графика, чтобы линия не пересекала подписи.
                float cp1x = x1 + (x2 - xa) / 6f;
                float cp1y = clamp(y1 + (y2 - ya) / 6f, top, bottom);
                float cp2x = x2 - (xb - x1) / 6f;
                float cp2y = clamp(y2 - (yb - y1) / 6f, top, bottom);
                path.cubicTo(cp1x, cp1y, cp2x, cp2y, x2, y2);
            }
            canvas.drawPath(path, linePaint);
        }

        if (selectedVisible) {
            long value = values.get(selected);
            if (value > 0) {
                float cx = xFor(selected - start, left, slot);
                float cy = yFor(value, max, bottom, maxHeight);
                canvas.drawCircle(cx, cy, dp(5.2f), haloPaint);
                canvas.drawCircle(cx, cy, dp(3.1f), dotPaint);
            }
        }

        int step = Math.max(1, (int) Math.ceil(count / 6.0));
        float lastLabelRight = -100000f;
        float baselineY = height - dp(5);
        for (int pos = 0; pos < count; pos++) {
            if (pos % step != 0 && pos != count - 1) {
                continue;
            }
            int global = start + pos;
            if (global >= labels.size() || labels.get(global) == null) {
                continue;
            }
            String label = labels.get(global);
            float textWidth = labelPaint.measureText(label);
            float cx = xFor(pos, left, slot);
            float tx = Math.max(left + textWidth / 2f, Math.min(right - textWidth / 2f, cx));
            if (tx - textWidth / 2f < lastLabelRight + dp(4) && pos != count - 1) {
                continue;
            }
            canvas.drawText(label, tx, baselineY, labelPaint);
            lastLabelRight = tx + textWidth / 2f;
        }
    }

    private float xFor(int visiblePos, float left, float slot) {
        return left + slot * (visiblePos + 0.5f);
    }

    private float yFor(long value, long max, float bottom, float maxHeight) {
        if (max <= 0) {
            return bottom;
        }
        return bottom - (float) ((double) value / (double) max) * maxHeight;
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
