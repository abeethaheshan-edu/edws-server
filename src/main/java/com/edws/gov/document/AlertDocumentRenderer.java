package com.edws.gov.document;

import com.edws.gov.document.AlertDocumentContent.ApprovalRow;
import com.edws.gov.document.AlertDocumentContent.AreaRow;
import com.edws.gov.document.AlertDocumentContent.ContactRow;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AlertDocumentRenderer {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.of("Asia/Colombo"));
    private static final int MAX_AREA_ROWS = 18;
    private static final int MAX_CONTACT_ROWS = 12;
    private static final int PAGE_COUNT = 4;

    private AlertDocumentRenderer() {
    }

    public static List<BufferedImage> render(AlertDocumentContent content) {
        List<BufferedImage> pages = new ArrayList<>();
        pages.add(mapPage(content));
        pages.add(creatorDataPage(content));
        pages.add(populationPage(content));
        pages.add(furtherDetailsPage(content));
        return pages;
    }

    private static BufferedImage mapPage(AlertDocumentContent content) {
        PageCanvas page = new PageCanvas();
        letterhead(page, content);
        page.heading(content.title());
        page.labelAndValue("Disaster type", readable(content.disasterType()));
        page.labelAndValue("Severity", readable(content.severity()));
        page.labelAndValue("Affected area", content.islandWide() ? "Whole island" : content.areaName());
        page.labelAndValue("Status", readable(content.status()));

        page.subheading(content.islandWide() ? "Island-wide emergency" : "Affected area on the map of Sri Lanka");
        int mapTop = page.cursorY();
        int mapHeight = page.remainingHeight() - 40;
        Graphics2D graphics = page.graphics();
        if (content.islandWide()) {
            MapPainter.paintIslandMap(graphics,
                    new Rectangle(PageCanvas.MARGIN, mapTop, PageCanvas.CONTENT_WIDTH, mapHeight),
                    content.boundary(), true);
        } else {
            int islandWidth = 400;
            int gap = 24;
            MapPainter.paintIslandMap(graphics,
                    new Rectangle(PageCanvas.MARGIN, mapTop, islandWidth, mapHeight), content.boundary(), false);
            MapPainter.paintDetailMap(graphics,
                    new Rectangle(PageCanvas.MARGIN + islandWidth + gap, mapTop,
                            PageCanvas.CONTENT_WIDTH - islandWidth - gap, mapHeight),
                    content.boundary(), content.mapSnapshot());
        }
        page.moveDown(mapHeight + 12);
        page.note(content.mapSnapshot() == null
                ? "Left: locator on a simplified island outline. Right: the danger boundary with its coordinates."
                : "Left: locator on a simplified island outline. Right: the map captured when the boundary was drawn.");
        page.footer(content.referenceCode(), 1, PAGE_COUNT);
        return page.finish();
    }

    private static BufferedImage creatorDataPage(AlertDocumentContent content) {
        PageCanvas page = new PageCanvas();
        letterhead(page, content);
        page.heading("Alert details");

        page.subheading("Message");
        page.paragraph(content.description());

        page.subheading("Issued by");
        page.labelAndValue("Created by", content.createdBy());
        page.labelAndValue("Created at level", readable(content.creationLevel()));
        page.labelAndValue("Submitted", format(content.submittedAt()));
        page.labelAndValue("Released", format(content.releasedAt()));

        page.subheading("Coverage");
        page.labelAndValue("Affected area", content.islandWide() ? "Whole island" : content.areaName());
        page.labelAndValue("Districts", content.affectedDistricts().isEmpty()
                ? (content.islandWide() ? "All districts" : "-") : String.join(", ", content.affectedDistricts()));
        page.labelAndValue("Area of the boundary", content.islandWide() ? "-" : formatArea(content.areaSquareKm()));

        page.subheading("Situation reported by the creator");
        page.labelAndValue("Critical infrastructure", number(content.criticalInfrastructure()));
        page.labelAndValue("Displaced families", number(content.displacedFamilies()));
        page.labelAndValue("Casualties", number(content.casualties()));
        if (content.responseNotes() != null && !content.responseNotes().isBlank()) {
            page.subheading("Instructions and response notes");
            page.paragraph(content.responseNotes());
        }
        page.footer(content.referenceCode(), 2, PAGE_COUNT);
        return page.finish();
    }

    private static BufferedImage populationPage(AlertDocumentContent content) {
        PageCanvas page = new PageCanvas();
        letterhead(page, content);
        page.heading("Registered population in the affected area");
        page.note("Counts come from the household register kept by Grama Niladhari officers. No personal data is shown.");
        page.moveDown(16);

        page.statTiles(
                new String[]{"Area", "Properties", "Households", "People"},
                new String[]{content.islandWide() ? "Island" : formatArea(content.areaSquareKm()),
                        String.valueOf(content.properties()), String.valueOf(content.households()),
                        String.valueOf(content.people())});

        page.subheading("Properties by category");
        int[] categoryColumns = {700, 360};
        page.tableRow(new String[]{"Category", "Properties"}, categoryColumns, true);
        for (Map.Entry<String, Long> category : content.propertiesByCategory().entrySet()) {
            page.tableRow(new String[]{readable(category.getKey()), String.valueOf(category.getValue())},
                    categoryColumns, false);
        }
        if (content.propertiesByCategory().isEmpty()) {
            page.tableRow(new String[]{"No registered property in this area", "0"}, categoryColumns, false);
        }

        areaTable(page, "By district", content.districts());
        areaTable(page, "By GN division", content.gnDivisions());
        page.footer(content.referenceCode(), 3, PAGE_COUNT);
        return page.finish();
    }

    private static BufferedImage furtherDetailsPage(AlertDocumentContent content) {
        PageCanvas page = new PageCanvas();
        letterhead(page, content);
        page.heading("Further details");

        page.subheading("Emergency contacts for this area");
        int[] contactColumns = {390, 190, 190, 290};
        page.tableRow(new String[]{"Organisation", "Type", "Phone", "Address"}, contactColumns, true);
        List<ContactRow> contacts = content.thirdParties();
        for (ContactRow contact : contacts.subList(0, Math.min(contacts.size(), MAX_CONTACT_ROWS))) {
            page.tableRow(new String[]{contact.name(), readable(contact.type()), contact.phone(), contact.address()},
                    contactColumns, false);
        }
        if (contacts.isEmpty()) {
            page.tableRow(new String[]{"No organisation is registered for this area", "", "", ""}, contactColumns, false);
        }
        if (contacts.size() > MAX_CONTACT_ROWS) {
            page.note((contacts.size() - MAX_CONTACT_ROWS) + " more organisations are listed in the system.");
        }

        page.subheading("Approval record");
        int[] approvalColumns = {60, 150, 210, 180, 240, 220};
        page.tableRow(new String[]{"#", "Step", "Role", "Area", "Officer", "Decision"}, approvalColumns, true);
        for (ApprovalRow approval : content.approvals()) {
            String decision = approval.actedAt() == null
                    ? readable(approval.status())
                    : readable(approval.status()) + " " + format(approval.actedAt());
            page.tableRow(new String[]{String.valueOf(approval.order()), readable(approval.stage()),
                    readable(approval.role()), approval.area(), approval.actedBy(), decision}, approvalColumns, false);
        }
        if (content.approvals().isEmpty()) {
            page.tableRow(new String[]{"", "Not submitted yet", "", "", "", ""}, approvalColumns, false);
        }
        page.moveDown(20);
        page.note("This document is produced by the Early Disaster Warning System from the alert as approved. "
                + "Reference " + content.referenceCode() + ".");
        page.footer(content.referenceCode(), 4, PAGE_COUNT);
        return page.finish();
    }

    private static void areaTable(PageCanvas page, String title, List<AreaRow> rows) {
        if (rows.isEmpty()) {
            return;
        }
        page.subheading(title);
        int[] columns = {520, 180, 180, 180};
        page.tableRow(new String[]{"Area", "Properties", "Households", "People"}, columns, true);
        int shown = 0;
        for (AreaRow row : rows) {
            boolean roomForAnotherRow = page.remainingHeight() > 90;
            if (shown == MAX_AREA_ROWS || !roomForAnotherRow) {
                page.note((rows.size() - shown) + " more areas are listed in the system.");
                return;
            }
            page.tableRow(new String[]{row.name(), String.valueOf(row.properties()),
                    String.valueOf(row.households()), String.valueOf(row.people())}, columns, false);
            shown++;
        }
    }

    private static void letterhead(PageCanvas page, AlertDocumentContent content) {
        Graphics2D graphics = page.graphics();
        graphics.setColor(PageCanvas.BRAND);
        graphics.fillRect(0, 0, PageCanvas.WIDTH, 16);
        graphics.setColor(PageCanvas.INK);
        graphics.setFont(PageCanvas.font(Font.BOLD, 26));
        graphics.drawString("Disaster Management Centre, Sri Lanka", PageCanvas.MARGIN, 78);
        graphics.setColor(PageCanvas.MUTED);
        graphics.setFont(PageCanvas.font(Font.PLAIN, 17));
        graphics.drawString("EARLY DISASTER WARNING SYSTEM  |  OFFICIAL ALERT DOCUMENT", PageCanvas.MARGIN, 106);

        graphics.setFont(PageCanvas.font(Font.BOLD, 20));
        graphics.setColor(PageCanvas.DANGER);
        String reference = content.referenceCode();
        graphics.drawString(reference,
                PageCanvas.WIDTH - PageCanvas.MARGIN - graphics.getFontMetrics().stringWidth(reference), 78);
        graphics.setColor(PageCanvas.LINE);
        graphics.fillRect(PageCanvas.MARGIN, 126, PageCanvas.CONTENT_WIDTH, 2);
        page.moveDown(70);
    }

    private static String format(Instant instant) {
        return instant == null ? "-" : DATE_TIME.format(instant);
    }

    private static String formatArea(double squareKm) {
        return squareKm < 10 ? String.format("%.2f km2", squareKm) : String.format("%.0f km2", squareKm);
    }

    private static String number(Integer value) {
        return value == null ? "-" : String.valueOf(value);
    }

    private static String readable(String constant) {
        if (constant == null || constant.isBlank()) {
            return "-";
        }
        String lower = constant.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
