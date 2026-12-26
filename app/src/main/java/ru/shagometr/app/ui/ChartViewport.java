package ru.shagometr.app.ui;

/**
 * Состояние области просмотра графика: масштаб по оси времени, горизонтальная
 * прокрутка и выбранный столбец/точка. Не зависит от Android и покрыт JVM-тестами.
 *
 * Видимая часть — целое число соседних корзин (минут, часов, дней, месяцев).
 * При увеличении масштаба Y-ось автоматически пересчитывается по видимым значениям.
 */
public final class ChartViewport {
    private static final int MIN_VISIBLE = 2;

    private int totalCount = 0;
    private float zoom = 1f;
    private float start = 0f;
    private int selectedIndex = -1;

    public void setTotalCount(int count) {
        totalCount = Math.max(0, count);
        reset();
    }

    public void reset() {
        zoom = 1f;
        start = 0f;
        selectedIndex = -1;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public float getZoom() {
        return zoom;
    }

    public boolean isZoomed() {
        return zoom > 1.0001f;
    }

    public float getMaxZoom() {
        if (totalCount <= 0) {
            return 1f;
        }
        return totalCount / (float) Math.min(MIN_VISIBLE, totalCount);
    }

    public int getVisibleCount() {
        if (totalCount <= 0) {
            return 0;
        }
        int minVisible = Math.min(MIN_VISIBLE, totalCount);
        long rounded = Math.round(totalCount / (double) zoom);
        int visible = (int) Math.max(minVisible, Math.min(totalCount, rounded));
        return visible;
    }

    public int getStartIndex() {
        if (totalCount <= 0) {
            return 0;
        }
        int maxStart = totalCount - getVisibleCount();
        int value = Math.round(start);
        return Math.max(0, Math.min(maxStart, value));
    }

    /**
     * Изменяет масштаб, сохраняя под пальцами (anchorFraction) ту же корзину данных.
     */
    public void zoomBy(float scaleFactor, float anchorFraction) {
        if (totalCount <= 0 || !Float.isFinite(scaleFactor) || scaleFactor <= 0f) {
            return;
        }
        final float anchor = Float.isFinite(anchorFraction) ? clamp01(anchorFraction) : 0.5f;
        int visibleBefore = getVisibleCount();
        float anchorPosition = start + anchor * visibleBefore;
        float newZoom = Math.max(1f, Math.min(getMaxZoom(), zoom * scaleFactor));
        zoom = newZoom;
        int visibleAfter = getVisibleCount();
        start = anchorPosition - anchor * visibleAfter;
        clampStart();
        ensureSelectionVisible();
    }

    /**
     * Сдвигает видимую часть графика на deltaBuckets корзин (положительное значение —
     * вправо по времени).
     */
    public void panByBuckets(float deltaBuckets) {
        if (totalCount <= 0 || !Float.isFinite(deltaBuckets) || !isZoomed()) {
            return;
        }
        start += deltaBuckets;
        clampStart();
        ensureSelectionVisible();
    }

    /**
     * Индекс корзины под точкой касания: fraction — доля ширины области графика [0..1].
     */
    public int indexAtFraction(float fraction) {
        if (totalCount <= 0 || Float.isNaN(fraction)) {
            return -1;
        }
        float f = clamp01(fraction);
        int visible = getVisibleCount();
        int first = getStartIndex();
        int offset = (int) Math.floor(f * visible);
        if (offset < 0) {
            offset = 0;
        } else if (offset >= visible) {
            offset = visible - 1;
        }
        return Math.min(totalCount - 1, first + offset);
    }

    public void selectAtFraction(float fraction) {
        int index = indexAtFraction(fraction);
        if (index >= 0) {
            selectedIndex = index;
        }
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void clearSelection() {
        selectedIndex = -1;
    }

    private void ensureSelectionVisible() {
        if (selectedIndex < 0) {
            return;
        }
        int first = getStartIndex();
        if (selectedIndex < first || selectedIndex >= first + getVisibleCount()) {
            selectedIndex = -1;
        }
    }

    private void clampStart() {
        float maxStart = Math.max(0f, totalCount - getVisibleCount());
        if (!Float.isFinite(start)) {
            start = 0f;
        }
        start = Math.max(0f, Math.min(maxStart, start));
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
