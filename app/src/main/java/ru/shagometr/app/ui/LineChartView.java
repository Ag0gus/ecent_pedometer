package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import ru.shagometr.app.R;
import ru.shagometr.app.util.Formatters;

/**
 * Поминутный линейный график для периода «3 часа».
 *
 * Положительные значения (шаги за минуту) соединяются плавной линией.
 * Нулевые и отсутствующие значения разрывают линию: в эту минуту шагов не было.
 */
public class LineChartView extends View {
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Long> values = new ArrayList<>();
    private List<String> labels = new ArrayList<>();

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
        labelPaint.setColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        labelPaint.setTextSize(sp(11));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        maxPaint.setColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        maxPaint.setTextSize(sp(11));
        maxPaint.setTextAlign(Paint.Align.LEFT);
        baselinePaint.setColor(ContextCompat.getColor(getContext(), R.color.outline_soft));
        baselinePaint.setStrokeWidth(dp(1));
    }

    public void setData(List<Long> newValues, List<String> newLabels) {
        values = newValues == null ? new ArrayList<>() : new ArrayList<>(newValues);
        labels = newLabels == null ? new ArrayList<>() : new ArrayList<>(newLabels);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0 || values.isEmpty()) {
            return;
        }
        float left = dp(4);
        float right = width - dp(4);
        float top = dp(24);
        float bottom = height - dp(24);
        if (bottom <= top) {
            return;
        }
        canvas.drawLine(left, bottom, right, bottom, baselinePaint);

        long max = 0L;
        for (long value : values) {
            if (value > max) {
                max = value;
            }
        }
        if (max > 0) {
            canvas.drawText("макс " + Formatters.compact(max), left, dp(13), maxPaint);
        }

        int count = values.size();
        float slot = (right - left) / count;
        float maxHeight = bottom - top;

        int index = 0;
        while (index < count) {
            while (index < count && values.get(index) <= 0) {
                index++;
            }
            int segmentStart = index;
            while (index < count && values.get(index) > 0) {
                index++;
            }
            int segmentEnd = index - 1;
            if (segmentStart > segmentEnd || max <= 0) {
                continue;
            }
            if (segmentStart == segmentEnd) {
                // Одинокая минута с шагами: рисуем точку, чтобы её было видно.
                float cx = xFor(segmentStart, left, slot);
                float cy = yFor(values.get(segmentStart), max, bottom, maxHeight);
                canvas.drawCircle(cx, cy, dp(2.1f), dotPaint);
                continue;
            }
            Path path = new Path();
            float sx = xFor(segmentStart, left, slot);
            float sy = yFor(values.get(segmentStart), max, bottom, maxHeight);
            path.moveTo(sx, sy);
            for (int i = segmentStart; i < segmentEnd; i++) {
                int prev = Math.max(segmentStart, i - 1);
                int next = Math.min(segmentEnd, i + 2);
                float x1 = xFor(i, left, slot);
                float y1 = yFor(values.get(i), max, bottom, maxHeight);
                float x2 = xFor(i + 1, left, slot);
                float y2 = yFor(values.get(i + 1), max, bottom, maxHeight);
                float xa = xFor(prev, left, slot);
                float ya = yFor(values.get(prev), max, bottom, maxHeight);
                float xb = xFor(next, left, slot);
                float yb = yFor(values.get(next), max, bottom, maxHeight);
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

        int step = Math.max(1, (int) Math.ceil(count / 6.0));
        float lastLabelRight = -100000f;
        float baselineY = height - dp(5);
        for (int i = 0; i < count; i++) {
            if (i % step != 0 && i != count - 1) {
                continue;
            }
            if (i >= labels.size() || labels.get(i) == null) {
                continue;
            }
            String label = labels.get(i);
            float textWidth = labelPaint.measureText(label);
            float cx = xFor(i, left, slot);
            float tx = Math.max(left + textWidth / 2f, Math.min(right - textWidth / 2f, cx));
            if (tx - textWidth / 2f < lastLabelRight + dp(4) && i != count - 1) {
                continue;
            }
            canvas.drawText(label, tx, baselineY, labelPaint);
            lastLabelRight = tx + textWidth / 2f;
        }
    }

    private float xFor(int index, float left, float slot) {
        return left + slot * (index + 0.5f);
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

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }
}
