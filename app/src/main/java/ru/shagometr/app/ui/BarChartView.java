package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import ru.shagometr.app.R;

/**
 * Столбчатый график с масштабированием и сдвигом по оси времени.
 * Показывает только видимую после масштабирования часть данных; Y-ось
 * пересчитывается по максимуму видимых столбцов.
 */
public class BarChartView extends ZoomableChartView {
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zeroPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public BarChartView(Context context) {
        super(context);
        init();
    }

    public BarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BarChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        barPaint.setColor(ContextCompat.getColor(getContext(), R.color.accent));
        zeroPaint.setColor(ContextCompat.getColor(getContext(), R.color.outline_soft));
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
        int selected = viewport.getSelectedIndex();
        if (selected >= start && selected < start + count) {
            float sx = left + slot * (selected - start + 0.5f);
            canvas.drawLine(sx, top, sx, bottom, guidePaint);
        }

        // Для плотных серий (например, 180 минут за 3 часа) столбики должны быть уже слота,
        // иначе они сливаются в сплошную полосу.
        float barWidth = Math.max(dp(1), slot * 0.62f);
        float maxBarHeight = bottom - top;
        float radius = Math.min(dp(4), barWidth / 2f);
        for (int pos = 0; pos < count; pos++) {
            long value = values.get(start + pos);
            float barHeight;
            Paint paint;
            if (max <= 0 || value <= 0) {
                barHeight = dp(2);
                paint = zeroPaint;
            } else {
                barHeight = Math.max(dp(2), (float) ((double) value / max) * maxBarHeight);
                paint = barPaint;
            }
            float cx = left + slot * (pos + 0.5f);
            rect.set(cx - barWidth / 2f, bottom - barHeight, cx + barWidth / 2f, bottom);
            canvas.drawRoundRect(rect, radius, radius, paint);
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
            float cx = left + slot * (pos + 0.5f);
            float tx = Math.max(left + textWidth / 2f, Math.min(right - textWidth / 2f, cx));
            if (tx - textWidth / 2f < lastLabelRight + dp(4) && pos != count - 1) {
                continue;
            }
            canvas.drawText(label, tx, baselineY, labelPaint);
            lastLabelRight = tx + textWidth / 2f;
        }
    }
}
