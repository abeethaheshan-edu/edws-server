package com.edws.gov.geo;

import org.springframework.data.geo.Point;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;

import java.util.ArrayList;
import java.util.List;

public final class GeoMath {

    private static final double EARTH_RADIUS_KM = 6371.0088;
    private static final int MINIMUM_CORNERS = 3;

    private GeoMath() {
    }

    public record LatLng(double lat, double lng) {
    }

    public static List<LatLng> withoutClosingPoint(List<LatLng> corners) {
        List<LatLng> open = new ArrayList<>(corners);
        while (open.size() > 1 && open.get(0).equals(open.get(open.size() - 1))) {
            open.remove(open.size() - 1);
        }
        return open;
    }

    public static List<LatLng> surroundingBox(List<LatLng> corners, double marginDegrees) {
        double south = corners.stream().mapToDouble(LatLng::lat).min().orElse(0) - marginDegrees;
        double north = corners.stream().mapToDouble(LatLng::lat).max().orElse(0) + marginDegrees;
        double west = corners.stream().mapToDouble(LatLng::lng).min().orElse(0) - marginDegrees;
        double east = corners.stream().mapToDouble(LatLng::lng).max().orElse(0) + marginDegrees;
        return List.of(new LatLng(south, west), new LatLng(south, east), new LatLng(north, east), new LatLng(north, west));
    }

    public static boolean isValidPolygon(List<LatLng> corners) {
        List<LatLng> open = withoutClosingPoint(corners);
        return open.size() >= MINIMUM_CORNERS
                && open.stream().distinct().count() == open.size()
                && !crossesItself(open)
                && areaSquareKm(open) > 0;
    }

    public static double areaSquareKm(List<LatLng> corners) {
        List<LatLng> open = withoutClosingPoint(corners);
        if (open.size() < MINIMUM_CORNERS) {
            return 0;
        }
        double sum = 0;
        for (int index = 0; index < open.size(); index++) {
            LatLng current = open.get(index);
            LatLng next = open.get((index + 1) % open.size());
            double longitudeDelta = Math.toRadians(next.lng() - current.lng());
            sum += longitudeDelta
                    * (2 + Math.sin(Math.toRadians(current.lat())) + Math.sin(Math.toRadians(next.lat())));
        }
        return Math.abs(sum) * EARTH_RADIUS_KM * EARTH_RADIUS_KM / 2;
    }

    public static boolean crossesItself(List<LatLng> corners) {
        List<LatLng> open = withoutClosingPoint(corners);
        int count = open.size();
        for (int first = 0; first < count; first++) {
            for (int second = first + 1; second < count; second++) {
                boolean shareACorner = second == first + 1 || (first == 0 && second == count - 1);
                if (shareACorner) {
                    continue;
                }
                if (segmentsCross(open.get(first), open.get((first + 1) % count),
                        open.get(second), open.get((second + 1) % count))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static GeoJsonPolygon toGeoJsonPolygon(List<LatLng> corners) {
        List<LatLng> open = withoutClosingPoint(corners);
        List<Point> ring = new ArrayList<>();
        open.forEach(corner -> ring.add(new Point(corner.lng(), corner.lat())));
        ring.add(new Point(open.get(0).lng(), open.get(0).lat()));
        return new GeoJsonPolygon(ring);
    }

    public static boolean contains(List<LatLng> corners, LatLng point) {
        List<LatLng> open = withoutClosingPoint(corners);
        boolean inside = false;
        for (int index = 0, previous = open.size() - 1; index < open.size(); previous = index++) {
            LatLng a = open.get(index);
            LatLng b = open.get(previous);
            boolean straddles = (a.lat() > point.lat()) != (b.lat() > point.lat());
            if (straddles) {
                double crossingLng = (b.lng() - a.lng()) * (point.lat() - a.lat()) / (b.lat() - a.lat()) + a.lng();
                if (point.lng() < crossingLng) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }

    private static boolean segmentsCross(LatLng a, LatLng b, LatLng c, LatLng d) {
        double d1 = turn(c, d, a);
        double d2 = turn(c, d, b);
        double d3 = turn(a, b, c);
        double d4 = turn(a, b, d);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private static double turn(LatLng origin, LatLng target, LatLng point) {
        return (target.lng() - origin.lng()) * (point.lat() - origin.lat())
                - (target.lat() - origin.lat()) * (point.lng() - origin.lng());
    }
}
