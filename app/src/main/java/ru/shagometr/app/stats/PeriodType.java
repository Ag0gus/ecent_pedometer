package ru.shagometr.app.stats;

import ru.shagometr.app.R;

public enum PeriodType {
    HOUR("hour", R.string.period_hour),
    THREE_HOURS("three_hours", R.string.period_three_hours),
    DAY("day", R.string.period_day),
    WEEK("week", R.string.period_week),
    MONTH("month", R.string.period_month),
    YEAR("year", R.string.period_year),
    CUSTOM("custom", R.string.period_custom);

    public final String key;
    public final int titleRes;

    PeriodType(String key, int titleRes) {
        this.key = key;
        this.titleRes = titleRes;
    }
}
