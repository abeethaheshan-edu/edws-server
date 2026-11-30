package com.edws.gov.document;

import com.edws.gov.document.AlertDocumentContent.ApprovalRow;
import com.edws.gov.document.AlertDocumentContent.AreaRow;
import com.edws.gov.document.AlertDocumentContent.ContactRow;
import com.edws.gov.geo.GeoMath.LatLng;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AlertDocumentRendererTest {

    private static final List<LatLng> BOUNDARY = List.of(
            new LatLng(6.57, 79.95), new LatLng(6.56, 80.02), new LatLng(6.61, 80.05), new LatLng(6.64, 79.99));

    @Test
    @DisplayName("the document has four A4 pages: map, alert details, population and further details")
    void rendersFourPages() {
        List<BufferedImage> pages = AlertDocumentRenderer.render(content(false, BOUNDARY));

        assertEquals(4, pages.size());
        pages.forEach(page -> {
            assertEquals(PageCanvas.WIDTH, page.getWidth());
            assertEquals(PageCanvas.HEIGHT, page.getHeight());
        });
    }

    @Test
    @DisplayName("the danger area is drawn on the map page")
    void polygonIsMarkedOnTheMap() {
        BufferedImage withArea = AlertDocumentRenderer.render(content(false, BOUNDARY)).get(0);
        BufferedImage withAnotherArea = AlertDocumentRenderer.render(content(false, List.of(
                new LatLng(8.50, 80.30), new LatLng(8.45, 80.50), new LatLng(8.70, 80.45)))).get(0);

        assertNotEquals(dangerPixels(withArea), 0);
        assertNotEquals(pixelsAt(withArea), pixelsAt(withAnotherArea));
    }

    @Test
    @DisplayName("an island-wide alert renders without a boundary")
    void islandWideRenders() {
        assertEquals(4, AlertDocumentRenderer.render(content(true, List.of())).size());
    }

    @Test
    @DisplayName("the PDF sent to citizens holds the same four pages")
    void pdfHasTheSamePages() throws IOException {
        byte[] pdf = AlertPdfWriter.write(AlertDocumentRenderer.render(content(false, BOUNDARY)));

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertEquals(4, document.getNumberOfPages());
        }
    }

    private long dangerPixels(BufferedImage page) {
        long count = 0;
        for (int x = 0; x < page.getWidth(); x += 2) {
            for (int y = 400; y < page.getHeight() - 200; y += 2) {
                int rgb = page.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                if (red > 200 && green < 80 && blue < 80) {
                    count++;
                }
            }
        }
        return count;
    }

    private int pixelsAt(BufferedImage page) {
        int hash = 17;
        for (int x = 100; x < 480; x += 3) {
            for (int y = 500; y < 1500; y += 3) {
                hash = 31 * hash + page.getRGB(x, y);
            }
        }
        return hash;
    }

    private AlertDocumentContent content(boolean islandWide, List<LatLng> boundary) {
        return new AlertDocumentContent("DMC/2026/FL/0012", "Flood warning: Kalu Ganga lower basin", "FLOOD",
                "LEVEL_4", "APPROVED", "NATIONAL", islandWide, "Kalutara North", List.of("Kalutara"),
                "Water level has passed the major flood level.", "Move to higher ground.", 3, 120, 0,
                "Officer national-drawer", Instant.now(), Instant.now(), boundary, null, 34.2, 454,
                Map.of("HOUSE", 412L, "SHOP", 42L), 398, 1612,
                List.of(new AreaRow("Kalutara", 454, 398, 1612)),
                List.of(new AreaRow("Kalutara North", 300, 260, 1050)),
                List.of(new ContactRow("Kalutara North Police", "POLICE", "0342222222", "Galle Road", true)),
                List.of(new ApprovalRow(1, "REVIEW", "REVIEWER", "NATIONAL", "Head office", "APPROVED",
                        "R. Perera", Instant.now())));
    }
}
