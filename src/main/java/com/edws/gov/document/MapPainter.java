package com.edws.gov.document;

import com.edws.gov.document.SriLankaOutline.City;
import com.edws.gov.geo.GeoMath.LatLng;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.List;

public final class MapPainter {

    private static final Color SEA = new Color(226, 239, 250);
    private static final Color LAND = new Color(240, 243, 232);
    private static final Color COASTLINE = new Color(120, 140, 120);
    private static final Color DANGER_FILL = new Color(214, 40, 40, 90);
    private static final Color GRID = new Color(200, 208, 220);
    private static final double DETAIL_PADDING = 0.35;
    private static final double KM_PER_DEGREE_LATITUDE = 110.574;

    private MapPainter() {
    }

    private record Projection(Rectangle frame, double south, double north, double west, double east) {

        static Projection fitting(Rectangle frame, double south, double north, double west, double east) {
            double middleLatitude = Math.toRadians((south + north) / 2);
            double mapWidth = (east - west) * Math.cos(middleLatitude);
            double mapHeight = north - south;
            double frameRatio = (double) frame.width / frame.height;
            if (mapWidth / mapHeight < frameRatio) {
                double extra = (mapHeight * frameRatio - mapWidth) / Math.cos(middleLatitude) / 2;
                return new Projection(frame, south, north, west - extra, east + extra);
            }
            double extra = (mapWidth / frameRatio - mapHeight) / 2;
            return new Projection(frame, south - extra, north + extra, west, east);
        }

        int x(double lng) {
            return frame.x + (int) Math.round((lng - west) / (east - west) * frame.width);
        }

        int y(double lat) {
            return frame.y + (int) Math.round((north - lat) / (north - south) * frame.height);
        }
    }

    public static void paintIslandMap(Graphics2D graphics, Rectangle frame, List<LatLng> boundary, boolean islandWide) {
        Projection projection = Projection.fitting(frame, SriLankaOutline.SOUTH, SriLankaOutline.NORTH,
                SriLankaOutline.WEST, SriLankaOutline.EAST);
        graphics.setClip(frame);
        graphics.setColor(SEA);
        graphics.fill(frame);

        Path2D island = pathOf(SriLankaOutline.COAST, projection);
        graphics.setColor(islandWide ? DANGER_FILL : LAND);
        graphics.fill(island);
        graphics.setColor(islandWide ? PageCanvas.DANGER : COASTLINE);
        graphics.setStroke(new BasicStroke(islandWide ? 4f : 2f));
        graphics.draw(island);

        paintCities(graphics, projection);
        if (!islandWide && boundary.size() >= 3) {
            paintDangerArea(graphics, projection, boundary, 3f);
            paintMarker(graphics, projection, centreOf(boundary));
        }
        paintFrame(graphics, frame);
    }

    public static void paintDetailMap(Graphics2D graphics, Rectangle frame, List<LatLng> boundary, BufferedImage snapshot) {
        if (snapshot != null) {
            paintSnapshot(graphics, frame, snapshot);
            return;
        }
        double south = boundary.stream().mapToDouble(LatLng::lat).min().orElse(SriLankaOutline.SOUTH);
        double north = boundary.stream().mapToDouble(LatLng::lat).max().orElse(SriLankaOutline.NORTH);
        double west = boundary.stream().mapToDouble(LatLng::lng).min().orElse(SriLankaOutline.WEST);
        double east = boundary.stream().mapToDouble(LatLng::lng).max().orElse(SriLankaOutline.EAST);
        double latitudePadding = Math.max((north - south) * DETAIL_PADDING, 0.002);
        double longitudePadding = Math.max((east - west) * DETAIL_PADDING, 0.002);
        Projection projection = Projection.fitting(frame, south - latitudePadding, north + latitudePadding,
                west - longitudePadding, east + longitudePadding);

        graphics.setClip(frame);
        graphics.setColor(LAND);
        graphics.fill(frame);

        paintGrid(graphics, projection);
        paintCities(graphics, projection);
        paintDangerArea(graphics, projection, boundary, 4f);
        paintCorners(graphics, projection, boundary);
        paintScaleBar(graphics, projection);
        paintFrame(graphics, frame);
    }

    private static void paintSnapshot(Graphics2D graphics, Rectangle frame, BufferedImage snapshot) {
        double scale = Math.min((double) frame.width / snapshot.getWidth(), (double) frame.height / snapshot.getHeight());
        int width = (int) (snapshot.getWidth() * scale);
        int height = (int) (snapshot.getHeight() * scale);
        graphics.setClip(frame);
        graphics.setColor(PageCanvas.PANEL);
        graphics.fill(frame);
        graphics.drawImage(snapshot, frame.x + (frame.width - width) / 2, frame.y + (frame.height - height) / 2,
                width, height, null);
        paintFrame(graphics, frame);
    }

    private static void paintDangerArea(Graphics2D graphics, Projection projection, List<LatLng> boundary, float lineWidth) {
        Path2D area = pathOf(boundary, projection);
        graphics.setColor(DANGER_FILL);
        graphics.fill(area);
        graphics.setColor(PageCanvas.DANGER);
        graphics.setStroke(new BasicStroke(lineWidth));
        graphics.draw(area);
    }

    private static void paintMarker(Graphics2D graphics, Projection projection, LatLng centre) {
        int x = projection.x(centre.lng());
        int y = projection.y(centre.lat());
        graphics.setColor(PageCanvas.DANGER);
        graphics.setStroke(new BasicStroke(3f));
        graphics.drawOval(x - 22, y - 22, 44, 44);
        graphics.drawOval(x - 34, y - 34, 68, 68);
    }

    private static void paintCorners(Graphics2D graphics, Projection projection, List<LatLng> boundary) {
        graphics.setColor(PageCanvas.DANGER);
        for (LatLng corner : boundary) {
            graphics.fillOval(projection.x(corner.lng()) - 6, projection.y(corner.lat()) - 6, 12, 12);
        }
    }

    private static void paintCities(Graphics2D graphics, Projection projection) {
        graphics.setFont(PageCanvas.font(Font.PLAIN, 15));
        for (City city : SriLankaOutline.CITIES) {
            int x = projection.x(city.lng());
            int y = projection.y(city.lat());
            if (!projection.frame().contains(x, y)) {
                continue;
            }
            graphics.setColor(PageCanvas.INK);
            graphics.fillOval(x - 4, y - 4, 8, 8);
            graphics.setColor(PageCanvas.MUTED);
            int labelWidth = graphics.getFontMetrics().stringWidth(city.name());
            boolean fitsOnTheRight = x + 9 + labelWidth < projection.frame().x + projection.frame().width;
            graphics.drawString(city.name(), fitsOnTheRight ? x + 9 : x - 9 - labelWidth, y + 5);
        }
    }

    private static void paintGrid(Graphics2D graphics, Projection projection) {
        double step = gridStep(projection.north() - projection.south());
        graphics.setStroke(new BasicStroke(1f));
        graphics.setFont(PageCanvas.font(Font.PLAIN, 13));
        for (double lat = Math.ceil(projection.south() / step) * step; lat < projection.north(); lat += step) {
            int y = projection.y(lat);
            graphics.setColor(GRID);
            graphics.drawLine(projection.frame().x, y, projection.frame().x + projection.frame().width, y);
            graphics.setColor(PageCanvas.MUTED);
            graphics.drawString(String.format("%.3f N", lat), projection.frame().x + 8, y - 4);
        }
        for (double lng = Math.ceil(projection.west() / step) * step; lng < projection.east(); lng += step) {
            int x = projection.x(lng);
            graphics.setColor(GRID);
            graphics.drawLine(x, projection.frame().y, x, projection.frame().y + projection.frame().height);
            graphics.setColor(PageCanvas.MUTED);
            graphics.drawString(String.format("%.3f E", lng), x + 4, projection.frame().y + projection.frame().height - 8);
        }
    }

    private static double gridStep(double latitudeSpan) {
        double[] steps = {0.001, 0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1};
        for (double step : steps) {
            if (latitudeSpan / step <= 6) {
                return step;
            }
        }
        return 1;
    }

    private static void paintScaleBar(Graphics2D graphics, Projection projection) {
        double kmPerPixel = (projection.north() - projection.south()) * KM_PER_DEGREE_LATITUDE / projection.frame().height;
        double[] lengths = {0.1, 0.2, 0.5, 1, 2, 5, 10, 20, 50, 100};
        double barKm = lengths[0];
        for (double length : lengths) {
            if (length / kmPerPixel <= 220) {
                barKm = length;
            }
        }
        int barPixels = (int) Math.round(barKm / kmPerPixel);
        int x = projection.frame().x + projection.frame().width - barPixels - 30;
        int y = projection.frame().y + 40;
        graphics.setColor(PageCanvas.INK);
        graphics.setStroke(new BasicStroke(3f));
        graphics.drawLine(x, y, x + barPixels, y);
        graphics.drawLine(x, y - 6, x, y + 6);
        graphics.drawLine(x + barPixels, y - 6, x + barPixels, y + 6);
        graphics.setFont(PageCanvas.font(Font.BOLD, 15));
        String label = barKm < 1 ? (int) (barKm * 1000) + " m" : (int) barKm + " km";
        graphics.drawString(label, x, y - 12);
    }

    private static void paintFrame(Graphics2D graphics, Rectangle frame) {
        graphics.setClip(null);
        graphics.setColor(PageCanvas.LINE);
        graphics.setStroke(new BasicStroke(2f));
        graphics.draw(frame);
    }

    private static Path2D pathOf(List<LatLng> corners, Projection projection) {
        Path2D path = new Path2D.Double();
        for (int index = 0; index < corners.size(); index++) {
            LatLng corner = corners.get(index);
            if (index == 0) {
                path.moveTo(projection.x(corner.lng()), projection.y(corner.lat()));
            } else {
                path.lineTo(projection.x(corner.lng()), projection.y(corner.lat()));
            }
        }
        path.closePath();
        return path;
    }

    private static LatLng centreOf(List<LatLng> boundary) {
        double lat = boundary.stream().mapToDouble(LatLng::lat).average().orElse(0);
        double lng = boundary.stream().mapToDouble(LatLng::lng).average().orElse(0);
        return new LatLng(lat, lng);
    }
}
