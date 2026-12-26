package ru.shagometr.app.ui;

/**
 * Распознаёт горизонтальный свайп справа налево.
 * Не зависит от Android — покрыт JVM-тестами; MainActivity передаёт сюда координаты касаний.
 */
public final class SwipeLeftDetector {
    private final float touchSlop;
    private final float minDistance;

    private float downX;
    private float downY;
    private boolean tracking;
    private boolean decided;
    private boolean horizontal;

    public SwipeLeftDetector(float touchSlop, float minDistance) {
        this.touchSlop = Math.max(1f, touchSlop);
        this.minDistance = Math.max(this.touchSlop, minDistance);
    }

    public void onDown(float x, float y) {
        downX = x;
        downY = y;
        tracking = true;
        decided = false;
        horizontal = false;
    }

    public void onMove(float x, float y) {
        if (!tracking || decided) {
            return;
        }
        float dx = x - downX;
        float dy = y - downY;
        if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
            decided = true;
            horizontal = Math.abs(dx) > Math.abs(dy);
        }
    }

    /**
     * Возвращает true, если жест был именно горизонтальным свайпом влево
     * на расстояние не меньше minDistance и явно левее, чем вверх/вниз.
     */
    public boolean onUp(float x, float y) {
        if (!tracking) {
            return false;
        }
        tracking = false;
        float dx = x - downX;
        float dy = y - downY;
        if (!decided) {
            if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                decided = true;
                horizontal = Math.abs(dx) > Math.abs(dy);
            } else {
                return false;
            }
        }
        return horizontal && dx <= -minDistance && Math.abs(dx) > Math.abs(dy) * 1.4f;
    }

    public void cancel() {
        tracking = false;
    }
}
