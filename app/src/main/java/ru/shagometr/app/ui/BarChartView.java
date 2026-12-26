package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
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
 * Простой столбчатый график без сторонних библиотек.
 * Подписи показываются разреженно, чтобы не наезжать друг на друга.
 */
public class BarChartView extends View {
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zeroPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private List<Long> values = new ArrayList<>();
    private List<String> labels = new ArrayList<>();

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
        float barWidth = Math.max(dp(2), slot * 0.62f);
        float maxBarHeight = bottom - top;
        float radius = Math.min(dp(4), barWidth / 2f);
        for (int i = 0; i < count; i++) {
            long value = values.get(i);
            float barHeight;
            Paint paint;
            if (max <= 0 || value <= 0) {
                barHeight = dp(2);
                paint = zeroPaint;
            } else {
                barHeight = Math.max(dp(2), (float) ((double) value / max) * maxBarHeight);
                paint = barPaint;
            }
            float cx = left + slot * (i + 0.5f);
            rect.set(cx - barWidth / 2f, bottom - barHeight, cx + barWidth / 2f, bottom);
            canvas.drawRoundRect(rect, radius, radius, paint);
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
            float cx = left + slot * (i + 0.5f);
            float tx = Math.max(left + textWidth / 2f, Math.min(right - textWidth / 2f, cx));
            if (tx - textWidth / 2f < lastLabelRight + dp(4) && i != count - 1) {
                continue;
            }
            canvas.drawText(label, tx, baselineY, labelPaint);
            lastLabelRight = tx + textWidth / 2f;
        }
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }
}
