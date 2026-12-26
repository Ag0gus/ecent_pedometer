package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import ru.shagometr.app.R;
import ru.shagometr.app.util.Formatters;

/**
 * Общая основа для столбчатого и линейного графиков:
 *  - масштабирование двумя пальцами по горизонтали;
 *  - сдвиг графика пальцем в увеличенном состоянии;
 *  - касание — показать точное значение выбранного интервала;
 *  - двойное касание — сбросить масштаб.
 */
public abstract class ZoomableChartView extends View {
    protected List<Long> values = new ArrayList<>();
    protected List<String> labels = new ArrayList<>();
    protected final ChartViewport viewport = new ChartViewport();
    protected final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;

    public ZoomableChartView(Context context) {
        super(context);
        initTouch(context);
    }

    public ZoomableChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        initTouch(context);
    }

    public ZoomableChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initTouch(context);
    }

    private void initTouch(Context context) {
        guidePaint.setColor(ContextCompat.getColor(context, R.color.text_secondary));
        guidePaint.setAlpha(80);
        guidePaint.setStrokeWidth(dp(1f));
        guidePaint.setStyle(Paint.Style.STROKE);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                float width = plotWidth();
                if (width <= 0f) {
                    return false;
                }
                float anchor = (detector.getFocusX() - plotLeft()) / width;
                viewport.zoomBy(detector.getScaleFactor(), anchor);
                invalidate();
                return true;
            }
        });
        scaleDetector.setQuickScaleEnabled(false);

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                                    float distanceX, float distanceY) {
                if (scaleDetector.isInProgress() || !viewport.isZoomed()) {
                    return false;
                }
                float width = plotWidth();
                if (width > 0f) {
                    viewport.panByBuckets(distanceX / width * viewport.getVisibleCount());
                    invalidate();
                    return true;
                }
                return false;
            }

            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                float width = plotWidth();
                if (width > 0f) {
                    viewport.selectAtFraction((e.getX() - plotLeft()) / width);
                    performClick();
                    invalidate();
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                viewport.reset();
                invalidate();
                return true;
            }
        });
    }

    public void setData(List<Long> newValues, List<String> newLabels) {
        values = newValues == null ? new ArrayList<>() : new ArrayList<>(newValues);
        labels = newLabels == null ? new ArrayList<>() : new ArrayList<>(newLabels);
        viewport.setTotalCount(values.size());
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (values.isEmpty()) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (viewport.isZoomed()) {
                requestParentDisallow(true);
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            requestParentDisallow(true);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (event.getPointerCount() > 1 || scaleDetector.isInProgress() || viewport.isZoomed()) {
                requestParentDisallow(true);
            }
        }
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            requestParentDisallow(false);
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void requestParentDisallow(boolean disallow) {
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
        }
    }

    protected float plotLeft() {
        return dp(4f);
    }

    protected float plotRight() {
        return getWidth() - dp(4f);
    }

    protected float plotTop() {
        return dp(24f);
    }

    protected float plotBottom() {
        return getHeight() - dp(24f);
    }

    protected float plotWidth() {
        return Math.max(1f, plotRight() - plotLeft());
    }

    protected long maxVisibleValue() {
        if (values.isEmpty()) {
            return 0L;
        }
        int start = viewport.getStartIndex();
        int end = Math.min(values.size(), start + viewport.getVisibleCount());
        long max = 0L;
        for (int i = start; i < end; i++) {
            long value = values.get(i);
            if (value > max) {
                max = value;
            }
        }
        return max;
    }

    /**
     * Текст в левом верхнем углу: «макс N» либо точное значение выбранного интервала.
     */
    protected String headerText() {
        int selected = viewport.getSelectedIndex();
        if (selected >= 0 && selected < values.size()) {
            long value = values.get(selected);
            String valueText = Formatters.formatSteps(value) + " "
                    + Formatters.pluralRu(value, "шаг", "шага", "шагов");
            String label = selected < labels.size() && labels.get(selected) != null ? labels.get(selected) : "";
            return label.isEmpty() ? valueText : label + " · " + valueText;
        }
        long max = maxVisibleValue();
        return max > 0 ? "макс " + Formatters.compact(max) : "";
    }

    protected void drawHeader(Canvas canvas, Paint paint) {
        String header = headerText();
        if (!header.isEmpty()) {
            canvas.drawText(header, plotLeft(), dp(13f), paint);
        }
        if (viewport.isZoomed()) {
            Paint.Align oldAlign = paint.getTextAlign();
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText("×" + Formatters.oneDecimal(viewport.getZoom()),
                    plotRight(), dp(13f), paint);
            paint.setTextAlign(oldAlign);
        }
    }

    protected float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    protected float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }
}
