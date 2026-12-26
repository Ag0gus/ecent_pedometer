package ru.shagometr.app.data;

/**
 * Одна точка геолокации.
 */
public final class LocationPoint {
    public final long timestampMs;
    public final double lat;
    public final double lon;
    public final Double accuracyM;
    public final Double altitudeM;
    public final String provider;
    public final int tzOffsetMin;

    public LocationPoint(long timestampMs, double lat, double lon, Double accuracyM,
                         Double altitudeM, String provider, int tzOffsetMin) {
        this.timestampMs = timestampMs;
        this.lat = lat;
        this.lon = lon;
        this.accuracyM = accuracyM;
        this.altitudeM = altitudeM;
        this.provider = provider;
        this.tzOffsetMin = tzOffsetMin;
    }
}
