package com.edws.gov.document;

import com.edws.gov.geo.GeoMath.LatLng;

import java.util.List;

public final class SriLankaOutline {

    public static final double SOUTH = 5.85;
    public static final double NORTH = 9.90;
    public static final double WEST = 79.55;
    public static final double EAST = 82.00;

    public static final List<LatLng> COAST = List.of(
            new LatLng(9.83, 80.23),
            new LatLng(9.65, 80.42),
            new LatLng(9.50, 80.55),
            new LatLng(9.27, 80.81),
            new LatLng(9.00, 80.95),
            new LatLng(8.75, 81.10),
            new LatLng(8.57, 81.23),
            new LatLng(8.52, 81.32),
            new LatLng(8.13, 81.42),
            new LatLng(7.93, 81.56),
            new LatLng(7.72, 81.70),
            new LatLng(7.42, 81.83),
            new LatLng(7.22, 81.85),
            new LatLng(7.02, 81.88),
            new LatLng(6.85, 81.83),
            new LatLng(6.65, 81.77),
            new LatLng(6.50, 81.70),
            new LatLng(6.35, 81.52),
            new LatLng(6.22, 81.33),
            new LatLng(6.12, 81.12),
            new LatLng(6.02, 80.80),
            new LatLng(5.92, 80.59),
            new LatLng(5.95, 80.54),
            new LatLng(5.97, 80.42),
            new LatLng(6.03, 80.21),
            new LatLng(6.14, 80.10),
            new LatLng(6.24, 80.05),
            new LatLng(6.42, 80.00),
            new LatLng(6.58, 79.96),
            new LatLng(6.71, 79.90),
            new LatLng(6.93, 79.84),
            new LatLng(7.21, 79.83),
            new LatLng(7.58, 79.79),
            new LatLng(7.95, 79.74),
            new LatLng(8.23, 79.76),
            new LatLng(8.45, 79.82),
            new LatLng(8.70, 79.92),
            new LatLng(8.90, 79.93),
            new LatLng(9.10, 79.72),
            new LatLng(9.02, 79.92),
            new LatLng(9.05, 80.05),
            new LatLng(9.30, 80.12),
            new LatLng(9.50, 80.20),
            new LatLng(9.60, 80.05),
            new LatLng(9.74, 79.87),
            new LatLng(9.82, 80.03));

    public record City(String name, double lat, double lng) {
    }

    public static final List<City> CITIES = List.of(
            new City("Colombo", 6.93, 79.86),
            new City("Kandy", 7.29, 80.63),
            new City("Galle", 6.03, 80.22),
            new City("Jaffna", 9.66, 80.02),
            new City("Trincomalee", 8.57, 81.23),
            new City("Batticaloa", 7.72, 81.69),
            new City("Anuradhapura", 8.31, 80.40),
            new City("Badulla", 6.99, 81.06),
            new City("Ratnapura", 6.68, 80.40),
            new City("Kurunegala", 7.49, 80.36),
            new City("Hambantota", 6.12, 81.12));

    private SriLankaOutline() {
    }
}
