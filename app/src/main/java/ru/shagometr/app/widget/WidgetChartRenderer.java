package ru.shagometr.app.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.core.content.ContextCompat;

import java.util.List;

import ru.shagometr.app.R;

/**
 * Рисует компактный поминутно-часовой график для виджета (без интерактивности).
 * Нулевые значения дают разрыв линии, как и в основном приложении.
 */
public final class WidgetChartRenderer {
    private WidgetChartRenderer() {
    }

    public static Bitmap renderLineChart(Context context, List<Long> values, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        if (values == null || values.isEmpty() || width <= 0 || height <= 0) {
            return bitmap;
        }
        Canvas canvas = new Canvas(bitmap);
        int accent = ContextCompat.getColor(context, R.color.accent);

        Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(accent);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Math.max(2f, width * 0.022f));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridPaint.setColor(accent);
        gridPaint.setAlpha(42);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Math.max(1f, width * 0.006f));

        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setColor(accent);
        dotPaint.setStyle(Paint.Style.FILL);

        float left = width * 0.035f;
        float right = width - width * 0.035f;
        float top = height * 0.06f;
        float bottom = height - height * 0.045f;
        for (int g = 1; g <= 3; g++) {
            float gy = bottom - (bottom - top) * g / 3f;
            canvas.drawLine(left, gy, right, gy, gridPaint);
        }
        canvas.drawLine(left, bottom, right, bottom, gridPaint);

        int count = values.size();
        long max = 0L;
        for (long value : values) {
            if (value > max) {
                max = value;
            }
        }
        if (max <= 0L) {
            return bitmap;
        }
        float slot = (right - left) / count;
        float maxHeight = bottom - top;

        int index = 0;
        while (index < count) {
            while (index < count && values.get(index) <= 0) {
                index++;
            }
            int segStart = index;
            while (index < count && values.get(index) > 0) {
                index++;
            }
            int segEnd = index - 1;
            if (segStart > segEnd) {
                continue;
            }
            if (segStart == segEnd) {
                float cx = xFor(segStart, left, slot);
                float cy = yFor(values.get(segStart), max, bottom, maxHeight);
                canvas.drawCircle(cx, cy, Math.max(2.2f, width * 0.012f), dotPaint);
                continue;
            }
            Path path = new Path();
            float sx = xFor(segStart, left, slot);
            float sy = yFor(values.get(segStart), max, bottom, maxHeight);
            path.moveTo(sx, sy);
            for (int i = segStart; i < segEnd; i++) {
                int prev = Math.max(segStart, i - 1);
                int next = Math.min(segEnd, i + 2);
                float x1 = xFor(i, left, slot);
                float x2 = xFor(i + 1, left, slot);
                float xa = xFor(prev, left, slot);
                float xb = xFor(next, left, slot);
                float y1 = yFor(values.get(i), max, bottom, maxHeight);
                float y2 = yFor(values.get(i + 1), max, bottom, maxHeight);
                float ya = yFor(values.get(prev), max, bottom, maxHeight);
                float yb = yFor(values.get(next), max, bottom, maxHeight);
                float cp1x = x1 + (x2 - xa) / 6f;
                float cp1y = clamp(y1 + (y2 - ya) / 6f, top, bottom);
                float cp2x = x2 - (xb - x1) / 6f;
                float cp2y = clamp(y2 - (yb - y1) / 6f, top, bottom);
                path.cubicTo(cp1x, cp1y, cp2x, cp2y, x2, y2);
            }
            canvas.drawPath(path, linePaint);
        }
        return bitmap;
    }

    /**
     * Столбики по часам для виджета: лучше заполняют высокий узкий график 2×10.
     */
    public static Bitmap renderHourlyBars(Context context, List<Long> values, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        if (values == null || values.isEmpty() || width <= 0 || height <= 0) {
            return bitmap;
        }
        Canvas canvas = new Canvas(bitmap);
        int accent = ContextCompat.getColor(context, R.color.accent);

        Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        barPaint.setColor(accent);
        barPaint.setStyle(Paint.Style.FILL);

        Paint zeroPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        zeroPaint.setColor(accent);
        zeroPaint.setAlpha(48);
        zeroPaint.setStyle(Paint.Style.FILL);

        Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridPaint.setColor(accent);
        gridPaint.setAlpha(42);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Math.max(1f, width * 0.006f));

        float left = width * 0.03f;
        float right = width - width * 0.03f;
        float top = height * 0.06f;
        float bottom = height - height * 0.035f;
        for (int g = 1; g <= 3; g++) {
            float gy = bottom - (bottom - top) * g / 3f;
            canvas.drawLine(left, gy, right, gy, gridPaint);
        }
        canvas.drawLine(left, bottom, right, bottom, gridPaint);

        long max = 0L;
        for (long value : values) {
            if (value > max) {
                max = value;
            }
        }
        if (max <= 0L) {
            return bitmap;
        }
        int count = values.size();
        float slot = (right - left) / count;
        float barWidth = Math.max(1f, slot * 0.64f);
        float radius = Math.min(barWidth / 2f, width * 0.025f);
        float stub = Math.max(1.5f, height * 0.006f);
        RectF rect = new RectF();
        for (int i = 0; i < count; i++) {
            long value = values.get(i);
            float cx = left + slot * (i + 0.5f);
            float barHeight = value > 0
                    ? Math.max(stub, (float) ((double) value / max) * (bottom - top))
                    : stub;
            rect.set(cx - barWidth / 2f, bottom - barHeight, cx + barWidth / 2f, bottom);
            canvas.drawRoundRect(rect, radius, radius, value > 0 ? barPaint : zeroPaint);
        }
        return bitmap;
    }

    private static float xFor(int index, float left, float slot) {
        return left + slot * (index + 0.5f);
    }

    private static float yFor(long value, long max, float bottom, float maxHeight) {
        return bottom - (float) ((double) value / (double) max) * maxHeight;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
