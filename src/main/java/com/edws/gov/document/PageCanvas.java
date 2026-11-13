package com.edws.gov.document;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

public class PageCanvas {

    public static final int WIDTH = 1240;
    public static final int HEIGHT = 1754;
    public static final int MARGIN = 90;
    public static final int CONTENT_WIDTH = WIDTH - 2 * MARGIN;

    public static final Color INK = new Color(11, 28, 48);
    public static final Color MUTED = new Color(107, 114, 128);
    public static final Color LINE = new Color(220, 224, 232);
    public static final Color PANEL = new Color(244, 247, 253);
    public static final Color BRAND = new Color(26, 92, 243);
    public static final Color DANGER = new Color(214, 40, 40);

    private static final String FONT_FAMILY = Font.SANS_SERIF;
    private static final int FOOTER_HEIGHT = 120;

    private final BufferedImage image;
    private final Graphics2D graphics;
    private int cursorY = MARGIN;

    public PageCanvas() {
        image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
    }

    public Graphics2D graphics() {
        return graphics;
    }

    public int cursorY() {
        return cursorY;
    }

    public void moveDown(int pixels) {
        cursorY += pixels;
    }

    public int remainingHeight() {
        return HEIGHT - FOOTER_HEIGHT - cursorY;
    }

    public void heading(String text) {
        writeLine(text, Font.BOLD, 34, INK);
        moveDown(10);
    }

    public void subheading(String text) {
        moveDown(14);
        writeLine(text, Font.BOLD, 24, BRAND);
        graphics.setColor(LINE);
        graphics.fillRect(MARGIN, cursorY, CONTENT_WIDTH, 2);
        moveDown(18);
    }

    public void paragraph(String text) {
        for (String line : wrap(text, font(Font.PLAIN, 20), CONTENT_WIDTH)) {
            writeLine(line, Font.PLAIN, 20, INK);
        }
        moveDown(8);
    }

    public void note(String text) {
        for (String line : wrap(text, font(Font.PLAIN, 16), CONTENT_WIDTH)) {
            writeLine(line, Font.PLAIN, 16, MUTED);
        }
    }

    public void labelAndValue(String label, String value) {
        int labelWidth = 330;
        graphics.setFont(font(Font.PLAIN, 19));
        graphics.setColor(MUTED);
        graphics.drawString(label, MARGIN, cursorY + 22);

        List<String> lines = wrap(value == null || value.isBlank() ? "-" : value,
                font(Font.BOLD, 19), CONTENT_WIDTH - labelWidth);
        graphics.setFont(font(Font.BOLD, 19));
        graphics.setColor(INK);
        for (String line : lines) {
            graphics.drawString(line, MARGIN + labelWidth, cursorY + 22);
            moveDown(30);
        }
        moveDown(4);
    }

    public void tableRow(String[] cells, int[] columnWidths, boolean header) {
        int rowHeight = 38;
        if (header) {
            graphics.setColor(PANEL);
            graphics.fillRect(MARGIN, cursorY, CONTENT_WIDTH, rowHeight);
        }
        graphics.setFont(font(header ? Font.BOLD : Font.PLAIN, 17));
        graphics.setColor(header ? MUTED : INK);
        int x = MARGIN + 12;
        for (int column = 0; column < cells.length; column++) {
            String cell = fit(cells[column] == null ? "-" : cells[column], graphics.getFontMetrics(),
                    columnWidths[column] - 16);
            graphics.drawString(cell, x, cursorY + 26);
            x += columnWidths[column];
        }
        graphics.setColor(LINE);
        graphics.fillRect(MARGIN, cursorY + rowHeight - 1, CONTENT_WIDTH, 1);
        moveDown(rowHeight);
    }

    public void statTiles(String[] labels, String[] values) {
        int gap = 20;
        int tileWidth = (CONTENT_WIDTH - gap * (labels.length - 1)) / labels.length;
        int tileHeight = 130;
        for (int index = 0; index < labels.length; index++) {
            int x = MARGIN + index * (tileWidth + gap);
            graphics.setColor(PANEL);
            graphics.fillRoundRect(x, cursorY, tileWidth, tileHeight, 18, 18);
            graphics.setColor(MUTED);
            graphics.setFont(font(Font.PLAIN, 17));
            graphics.drawString(labels[index], x + 20, cursorY + 38);
            graphics.setColor(INK);
            graphics.setFont(font(Font.BOLD, 40));
            graphics.drawString(values[index], x + 20, cursorY + 96);
        }
        moveDown(tileHeight + 24);
    }

    public void footer(String referenceCode, int pageNumber, int pageCount) {
        int y = HEIGHT - 70;
        graphics.setColor(LINE);
        graphics.fillRect(MARGIN, y - 28, CONTENT_WIDTH, 2);
        graphics.setFont(font(Font.PLAIN, 15));
        graphics.setColor(MUTED);
        graphics.drawString("Disaster Management Centre, Sri Lanka  |  " + referenceCode, MARGIN, y);
        String pages = "Page " + pageNumber + " of " + pageCount;
        graphics.drawString(pages, WIDTH - MARGIN - graphics.getFontMetrics().stringWidth(pages), y);
    }

    public BufferedImage finish() {
        graphics.dispose();
        return image;
    }

    public static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }

    private void writeLine(String text, int style, int size, Color color) {
        graphics.setFont(font(style, size));
        graphics.setColor(color);
        graphics.drawString(text, MARGIN, cursorY + size);
        moveDown((int) (size * 1.45));
    }

    private List<String> wrap(String text, Font font, int maxWidth) {
        FontMetrics metrics = graphics.getFontMetrics(font);
        List<String> lines = new ArrayList<>();
        for (String paragraph : (text == null ? "" : text).split("\\R")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.trim().split("\\s+")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (metrics.stringWidth(candidate) > maxWidth && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(candidate);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private String fit(String text, FontMetrics metrics, int maxWidth) {
        if (metrics.stringWidth(text) <= maxWidth) {
            return text;
        }
        String shortened = text;
        while (shortened.length() > 1 && metrics.stringWidth(shortened + "...") > maxWidth) {
            shortened = shortened.substring(0, shortened.length() - 1);
        }
        return shortened + "...";
    }
}
