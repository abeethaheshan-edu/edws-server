package com.edws.gov.geo;

import com.edws.gov.geo.GeoMath.LatLng;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoMathTest {

    private static final List<LatLng> ONE_KM_SQUARE_NEAR_KALUTARA = List.of(
            new LatLng(6.580000, 79.960000),
            new LatLng(6.580000, 79.969052),
            new LatLng(6.588993, 79.969052),
            new LatLng(6.588993, 79.960000));

    private static final List<LatLng> BOW_TIE = List.of(
            new LatLng(6.58, 79.96),
            new LatLng(6.59, 79.97),
            new LatLng(6.59, 79.96),
            new LatLng(6.58, 79.97));

    @Test
    @DisplayName("the area of a one kilometre square is one square kilometre")
    void areaOfKnownSquare() {
        assertEquals(1.0, GeoMath.areaSquareKm(ONE_KM_SQUARE_NEAR_KALUTARA), 0.01);
    }

    @Test
    @DisplayName("the area is the same whichever way round the corners are listed")
    void areaIgnoresDirection() {
        List<LatLng> reversed = new java.util.ArrayList<>(ONE_KM_SQUARE_NEAR_KALUTARA);
        java.util.Collections.reverse(reversed);

        assertEquals(GeoMath.areaSquareKm(ONE_KM_SQUARE_NEAR_KALUTARA), GeoMath.areaSquareKm(reversed), 1e-9);
    }

    @Test
    @DisplayName("a boundary that repeats its first point at the end is the same polygon")
    void closingPointIsIgnored() {
        List<LatLng> closed = new java.util.ArrayList<>(ONE_KM_SQUARE_NEAR_KALUTARA);
        closed.add(ONE_KM_SQUARE_NEAR_KALUTARA.get(0));

        assertEquals(GeoMath.areaSquareKm(ONE_KM_SQUARE_NEAR_KALUTARA), GeoMath.areaSquareKm(closed), 1e-9);
        assertTrue(GeoMath.isValidPolygon(closed));
    }

    @Test
    @DisplayName("a boundary whose edges cross is rejected")
    void crossingBoundaryIsInvalid() {
        assertTrue(GeoMath.crossesItself(BOW_TIE));
        assertFalse(GeoMath.isValidPolygon(BOW_TIE));
        assertFalse(GeoMath.crossesItself(ONE_KM_SQUARE_NEAR_KALUTARA));
    }

    @Test
    @DisplayName("fewer than three different points is not an area")
    void tooFewPointsIsInvalid() {
        assertFalse(GeoMath.isValidPolygon(List.of(new LatLng(6.58, 79.96), new LatLng(6.59, 79.97))));
        assertFalse(GeoMath.isValidPolygon(List.of(
                new LatLng(6.58, 79.96), new LatLng(6.58, 79.96), new LatLng(6.59, 79.97))));
    }

    @Test
    @DisplayName("the stored polygon is closed and uses longitude then latitude")
    void geoJsonRingIsClosed() {
        GeoJsonPolygon polygon = GeoMath.toGeoJsonPolygon(ONE_KM_SQUARE_NEAR_KALUTARA);

        assertEquals(5, polygon.getPoints().size());
        assertEquals(polygon.getPoints().get(0), polygon.getPoints().get(4));
        assertEquals(79.96, polygon.getPoints().get(0).getX(), 1e-9);
        assertEquals(6.58, polygon.getPoints().get(0).getY(), 1e-9);
    }

    @Test
    @DisplayName("a point is recognised as inside or outside the boundary")
    void pointInPolygon() {
        assertTrue(GeoMath.contains(ONE_KM_SQUARE_NEAR_KALUTARA, new LatLng(6.584, 79.964)));
        assertFalse(GeoMath.contains(ONE_KM_SQUARE_NEAR_KALUTARA, new LatLng(6.600, 79.964)));
    }
}
