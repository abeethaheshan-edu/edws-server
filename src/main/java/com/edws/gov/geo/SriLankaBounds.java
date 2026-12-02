package com.edws.gov.geo;

public final class SriLankaBounds {

    public static final double MIN_LATITUDE = 5.7;
    public static final double MAX_LATITUDE = 10.1;
    public static final double MIN_LONGITUDE = 79.4;
    public static final double MAX_LONGITUDE = 82.1;

    private SriLankaBounds() {
    }

    public static boolean contains(double latitude, double longitude) {
        return latitude >= MIN_LATITUDE && latitude <= MAX_LATITUDE
                && longitude >= MIN_LONGITUDE && longitude <= MAX_LONGITUDE;
    }

    public static boolean looksSwapped(double latitude, double longitude) {
        return !contains(latitude, longitude) && contains(longitude, latitude);
    }
}
