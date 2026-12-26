package ru.shagometr.app;

import com.google.android.gms.location.Priority;

/**
 * Три режима точности геолокации. Режим определяет приоритет запроса
 * к FusedLocationProviderClient и ориентировочную стоимость по батарее.
 */
public enum LocationMode {
    ECONOMY("economy", R.string.mode_economy_title, R.string.mode_economy_desc,
            Priority.PRIORITY_LOW_POWER),
    BALANCED("balanced", R.string.mode_balanced_title, R.string.mode_balanced_desc,
            Priority.PRIORITY_BALANCED_POWER_ACCURACY),
    PRECISE("precise", R.string.mode_precise_title, R.string.mode_precise_desc,
            Priority.PRIORITY_HIGH_ACCURACY);

    public final String prefValue;
    public final int titleRes;
    public final int descriptionRes;
    public final int priority;

    LocationMode(String prefValue, int titleRes, int descriptionRes, int priority) {
        this.prefValue = prefValue;
        this.titleRes = titleRes;
        this.descriptionRes = descriptionRes;
        this.priority = priority;
    }

    public static LocationMode fromValue(String value) {
        if (value != null) {
            for (LocationMode mode : values()) {
                if (mode.prefValue.equals(value)) {
                    return mode;
                }
            }
        }
        return BALANCED;
    }
}
