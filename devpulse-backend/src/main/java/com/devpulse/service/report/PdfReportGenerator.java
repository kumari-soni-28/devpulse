package com.devpulse.service.report;

import com.devpulse.dto.response.ReportPreviewResponse;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java PDF 1.4 vector report renderer producing branded multi-page PDF documents
 * with summary KPI cards, proportional bar charts, styled tables, and "Page X of Y" footers.
 */
@Component
public class PdfReportGenerator {

    private static final float PAGE_WIDTH = 595f;  // A4 width in pt
    private static final float PAGE_HEIGHT = 842f; // A4 height in pt
    private static final float MARGIN = 40f;
    private static final float CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN;
    private static final int MAX_PAGES = 40;
    private static final DateTimeFormatter TS_FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    public byte[] generatePdf(ReportPreviewResponse report) {
        List<StringBuilder> pages = new ArrayList<>();
        PageCursor cursor = new PageCursor(pages);

        drawHeaderBanner(cursor, report);
        drawMetadataBlock(cursor, report);
        drawSummaryMetrics(cursor, report.summaryMetrics());
        drawBarChart(cursor, report.chartBars());
        drawTable(cursor, report.tableHeaders(), report.tableRows(), report.truncated(), report.totalRowCount());

        int totalPages = pages.size();
        for (int i = 0; i < totalPages; i++) {
            drawFooter(pages.get(i), i + 1, totalPages);
        }
        return assemblePdfDocument(pages);
    }

    private void drawHeaderBanner(PageCursor cursor, ReportPreviewResponse report) {
        StringBuilder stream = cursor.current();
        float topY = PAGE_HEIGHT - 28f;
        float bannerHeight = 56f;
        float bannerBottom = topY - bannerHeight;

        // Indigo branded banner
        stream.append("0.31 0.27 0.90 rg ")
            .append(fmt(MARGIN)).append(' ').append(fmt(bannerBottom)).append(' ')
            .append(fmt(CONTENT_WIDTH)).append(' ').append(fmt(bannerHeight)).append(" re f\n");

        // Brand title & report type
        drawText(stream, "F2", 15, MARGIN + 16, bannerBottom + 33, "1 1 1", "DevPulse");
        drawText(stream, "F1", 10, MARGIN + 88, bannerBottom + 34, "0.90 0.92 1.0",
            "Engineering Intelligence & Governance Report");
        drawText(stream, "F2", 11, MARGIN + 16, bannerBottom + 13, "1 1 1",
            truncate(report.title(), 62));

        String badge = report.reportType() != null ? report.reportType().name().replace('_', ' ') : "REPORT";
        drawText(stream, "F1", 9, PAGE_WIDTH - MARGIN - 150, bannerBottom + 14, "0.92 0.94 1.0", badge);

        cursor.y = bannerBottom - 16f;
    }

    private void drawMetadataBlock(PageCursor cursor, ReportPreviewResponse report) {
        StringBuilder stream = cursor.current();
        float boxHeight = 46f;
        float boxBottom = cursor.y - boxHeight;

        stream.append("0.97 0.98 0.99 rg ")
            .append(fmt(MARGIN)).append(' ').append(fmt(boxBottom)).append(' ')
            .append(fmt(CONTENT_WIDTH)).append(' ').append(fmt(boxHeight)).append(" re f\n");
        stream.append("0.85 0.88 0.92 RG 0.7 w ")
            .append(fmt(MARGIN)).append(' ').append(fmt(boxBottom)).append(' ')
            .append(fmt(CONTENT_WIDTH)).append(' ').append(fmt(boxHeight)).append(" re S\n");

        String projectLabel = (report.projectKey() != null ? report.projectKey() + " - " : "")
            + (report.projectName() != null ? report.projectName() : "All Accessible Projects");
        String periodLabel = report.periodStart() + " to " + report.periodEnd();
        String devLabel = report.developerName() != null ? report.developerName() : "All Project Contributors";
        String genLabel = (report.generatedByUsername() != null ? "@" + report.generatedByUsername() : "System")
            + " | " + TS_FMT.format(report.generatedAt() != null ? report.generatedAt() : java.time.Instant.now());

        drawText(stream, "F2", 8.5f, MARGIN + 10, boxBottom + 29, "0.25 0.30 0.38", "Project:");
        drawText(stream, "F1", 8.5f, MARGIN + 55, boxBottom + 29, "0.10 0.13 0.20", truncate(projectLabel, 38));
        drawText(stream, "F2", 8.5f, MARGIN + 275, boxBottom + 29, "0.25 0.30 0.38", "Period:");
        drawText(stream, "F1", 8.5f, MARGIN + 318, boxBottom + 29, "0.10 0.13 0.20", periodLabel);

        drawText(stream, "F2", 8.5f, MARGIN + 10, boxBottom + 11, "0.25 0.30 0.38", "Filter:");
        drawText(stream, "F1", 8.5f, MARGIN + 55, boxBottom + 11, "0.10 0.13 0.20", truncate(devLabel, 38));
        drawText(stream, "F2", 8.5f, MARGIN + 275, boxBottom + 11, "0.25 0.30 0.38", "Generated:");
        drawText(stream, "F1", 8.5f, MARGIN + 328, boxBottom + 11, "0.10 0.13 0.20", truncate(genLabel, 36));

        cursor.y = boxBottom - 16f;
    }

    private void drawSummaryMetrics(PageCursor cursor, List<ReportPreviewResponse.MetricCard> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return;
        }
        cursor.ensureSpace(70f);
        drawSectionHeading(cursor, "Executive Summary Metrics");

        int cols = 4;
        float gap = 8f;
        float cardW = (CONTENT_WIDTH - gap * (cols - 1)) / cols;
        float cardH = 38f;

        for (int i = 0; i < metrics.size(); i++) {
            int col = i % cols;
            if (col == 0) {
                cursor.ensureSpace(cardH + 10f);
            }
            float x = MARGIN + col * (cardW + gap);
            float bottom = cursor.y - cardH;
            StringBuilder stream = cursor.current();

            stream.append("0.98 0.99 1.0 rg ")
                .append(fmt(x)).append(' ').append(fmt(bottom)).append(' ')
                .append(fmt(cardW)).append(' ').append(fmt(cardH)).append(" re f\n");
            stream.append("0.84 0.87 0.92 RG 0.6 w ")
                .append(fmt(x)).append(' ').append(fmt(bottom)).append(' ')
                .append(fmt(cardW)).append(' ').append(fmt(cardH)).append(" re S\n");

            ReportPreviewResponse.MetricCard card = metrics.get(i);
            drawText(stream, "F1", 7.5f, x + 7, bottom + 24, "0.40 0.45 0.55", truncate(card.label(), 22));
            drawText(stream, "F2", 11f, x + 7, bottom + 9, "0.08 0.12 0.22", truncate(card.value(), 18));

            if (col == cols - 1 || i == metrics.size() - 1) {
                cursor.y = bottom - 10f;
            }
        }
        cursor.y -= 6f;
    }

    private void drawBarChart(PageCursor cursor, List<ReportPreviewResponse.ChartBarItem> bars) {
        if (bars == null || bars.isEmpty()) {
            return;
        }
        int count = Math.min(bars.size(), 8);
        float rowH = 18f;
        cursor.ensureSpace(32f + count * rowH);
        drawSectionHeading(cursor, "Visual Metric Breakdown");

        double maxVal = 1.0;
        for (int i = 0; i < count; i++) {
            maxVal = Math.max(maxVal, bars.get(i).value());
        }

        float labelWidth = 145f;
        float valueWidth = 72f;
        float barAreaWidth = CONTENT_WIDTH - labelWidth - valueWidth - 16f;

        for (int i = 0; i < count; i++) {
            cursor.ensureSpace(rowH + 6f);
            ReportPreviewResponse.ChartBarItem item = bars.get(i);
            StringBuilder stream = cursor.current();
            float barY = cursor.y - 11f;

            drawText(stream, "F1", 8f, MARGIN, barY + 2, "0.20 0.25 0.35", truncate(item.label(), 26));

            // Track background
            float barX = MARGIN + labelWidth + 6f;
            stream.append("0.93 0.95 0.97 rg ")
                .append(fmt(barX)).append(' ').append(fmt(barY)).append(' ')
                .append(fmt(barAreaWidth)).append(" 10 re f\n");

            // Value bar
            double ratio = Math.max(0.0, Math.min(1.0, item.value() / maxVal));
            float fillW = Math.max(2f, (float) (barAreaWidth * ratio));
            String color = (i % 2 == 0) ? "0.31 0.27 0.90" : "0.05 0.58 0.53";
            stream.append(color).append(" rg ")
                .append(fmt(barX)).append(' ').append(fmt(barY)).append(' ')
                .append(fmt(fillW)).append(" 10 re f\n");

            drawText(stream, "F2", 8f, barX + barAreaWidth + 8f, barY + 2, "0.15 0.20 0.30",
                truncate(item.displayValue(), 12));

            cursor.y -= rowH;
        }
        cursor.y -= 10f;
    }

    private void drawTable(
            PageCursor cursor,
            List<String> headers,
            List<List<String>> rows,
            boolean truncated,
            int totalRowCount
    ) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        cursor.ensureSpace(54f);
        drawSectionHeading(cursor, "Detailed Records");

        int colCount = headers.size();
        float[] colWidths = computeColumnWidths(colCount);
        drawTableHeader(cursor, headers, colWidths);

        if (rows == null || rows.isEmpty()) {
            cursor.ensureSpace(22f);
            StringBuilder stream = cursor.current();
            drawText(stream, "F1", 8.5f, MARGIN + 6, cursor.y - 14f, "0.45 0.50 0.58",
                "No records matched the selected report filters.");
            cursor.y -= 24f;
            return;
        }

        float rowH = 17f;
        for (int r = 0; r < rows.size(); r++) {
            if (cursor.y - rowH < 58f) {
                if (!cursor.newPageIfAllowed()) {
                    drawTruncationNotice(cursor, "Page limit reached (" + MAX_PAGES + " pages). Export CSV for full rows.");
                    return;
                }
                drawSectionHeading(cursor, "Detailed Records (continued)");
                drawTableHeader(cursor, headers, colWidths);
            }
            List<String> row = rows.get(r);
            StringBuilder stream = cursor.current();
            float rowBottom = cursor.y - rowH;

            if (r % 2 == 1) {
                stream.append("0.97 0.98 0.99 rg ")
                    .append(fmt(MARGIN)).append(' ').append(fmt(rowBottom)).append(' ')
                    .append(fmt(CONTENT_WIDTH)).append(' ').append(fmt(rowH)).append(" re f\n");
            }
            stream.append("0.90 0.92 0.95 RG 0.4 w ")
                .append(fmt(MARGIN)).append(' ').append(fmt(rowBottom)).append(" m ")
                .append(fmt(MARGIN + CONTENT_WIDTH)).append(' ').append(fmt(rowBottom)).append(" l S\n");

            float x = MARGIN;
            for (int c = 0; c < colCount; c++) {
                String cell = c < row.size() && row.get(c) != null ? row.get(c) : "-";
                int maxChars = Math.max(8, (int) (colWidths[c] / 4.6f));
                drawText(stream, "F1", 7.5f, x + 4f, rowBottom + 5f, "0.12 0.16 0.24", truncate(cell, maxChars));
                x += colWidths[c];
            }
            cursor.y = rowBottom;
        }

        if (truncated) {
            drawTruncationNotice(cursor,
                "Display capped at " + rows.size() + " of " + totalRowCount + " rows to protect server resources.");
        }
    }

    private void drawTableHeader(PageCursor cursor, List<String> headers, float[] colWidths) {
        float headerH = 19f;
        cursor.ensureSpace(headerH + 18f);
        StringBuilder stream = cursor.current();
        float bottom = cursor.y - headerH;

        stream.append("0.15 0.20 0.35 rg ")
            .append(fmt(MARGIN)).append(' ').append(fmt(bottom)).append(' ')
            .append(fmt(CONTENT_WIDTH)).append(' ').append(fmt(headerH)).append(" re f\n");

        float x = MARGIN;
        for (int i = 0; i < headers.size(); i++) {
            int maxChars = Math.max(8, (int) (colWidths[i] / 4.8f));
            drawText(stream, "F2", 7.8f, x + 4f, bottom + 6f, "1 1 1", truncate(headers.get(i), maxChars));
            x += colWidths[i];
        }
        cursor.y = bottom;
    }

    private void drawSectionHeading(PageCursor cursor, String title) {
        StringBuilder stream = cursor.current();
        drawText(stream, "F2", 10.5f, MARGIN, cursor.y - 11f, "0.12 0.16 0.28", title);
        stream.append("0.80 0.84 0.90 RG 0.8 w ")
            .append(fmt(MARGIN)).append(' ').append(fmt(cursor.y - 15f)).append(" m ")
            .append(fmt(MARGIN + CONTENT_WIDTH)).append(' ').append(fmt(cursor.y - 15f)).append(" l S\n");
        cursor.y -= 23f;
    }

    private void drawTruncationNotice(PageCursor cursor, String note) {
        cursor.ensureSpace(20f);
        drawText(cursor.current(), "F1", 8f, MARGIN, cursor.y - 12f, "0.60 0.35 0.05", note);
        cursor.y -= 18f;
    }

    private void drawFooter(StringBuilder stream, int pageNumber, int totalPages) {
        stream.append("0.85 0.88 0.92 RG 0.5 w ")
            .append(fmt(MARGIN)).append(" 38 m ")
            .append(fmt(MARGIN + CONTENT_WIDTH)).append(" 38 l S\n");
        drawText(stream, "F1", 8f, MARGIN, 24f, "0.45 0.50 0.58",
            "DevPulse Analytics Platform | Exported Engineering Report");
        drawText(stream, "F2", 8f, PAGE_WIDTH - MARGIN - 65f, 24f, "0.35 0.40 0.48",
            "Page " + pageNumber + " of " + totalPages);
    }

    private float[] computeColumnWidths(int colCount) {
        float[] widths = new float[colCount];
        float each = CONTENT_WIDTH / colCount;
        for (int i = 0; i < colCount; i++) {
            widths[i] = each;
        }
        return widths;
    }

    private void drawText(StringBuilder stream, String fontKey, float size, float x, float y, String rgb, String text) {
        stream.append("BT /").append(fontKey).append(' ').append(fmt(size)).append(" Tf ")
            .append(rgb).append(" rg ")
            .append("1 0 0 1 ").append(fmt(x)).append(' ').append(fmt(y)).append(" Tm ")
            .append('(').append(escapePdfText(text)).append(") Tj ET\n");
    }

    private byte[] assemblePdfDocument(List<StringBuilder> pageStreams) {
        int pageCount = pageStreams.size();
        // Object IDs:
        // 1: Catalog, 2: Pages, 3: Helvetica (F1), 4: Helvetica-Bold (F2)
        // Each page i gets Page object = 5 + 2*i, Content object = 6 + 2*i
        List<Integer> offsets = new ArrayList<>();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n");

        // 1 Catalog
        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        // 2 Pages
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) {
            kids.append(5 + 2 * i).append(" 0 R ");
        }
        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [ " + kids + "] /Count " + pageCount + " >>\nendobj\n");

        // 3 Font F1
        offsets.add(out.size());
        writeAscii(out, "3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n");

        // 4 Font F2
        offsets.add(out.size());
        writeAscii(out, "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>\nendobj\n");

        for (int i = 0; i < pageCount; i++) {
            int pageObjId = 5 + 2 * i;
            int contentObjId = 6 + 2 * i;
            byte[] streamBytes = pageStreams.get(i).toString().getBytes(StandardCharsets.ISO_8859_1);

            offsets.add(out.size());
            writeAscii(out, pageObjId + " 0 obj\n"
                + "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> "
                + "/Contents " + contentObjId + " 0 R >>\nendobj\n");

            offsets.add(out.size());
            writeAscii(out, contentObjId + " 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
            out.writeBytes(streamBytes);
            writeAscii(out, "\nendstream\nendobj\n");
        }

        int xrefOffset = out.size();
        int totalObjs = offsets.size() + 1;
        writeAscii(out, "xref\n0 " + totalObjs + "\n");
        writeAscii(out, "0000000000 65535 f \n");
        for (int offset : offsets) {
            writeAscii(out, String.format("%010d 00000 n \n", offset));
        }
        writeAscii(out, "trailer\n<< /Size " + totalObjs + " /Root 1 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n");
        return out.toByteArray();
    }

    private void writeAscii(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    private String escapePdfText(String text) {
        if (text == null) {
            return "";
        }
        String sanitized = text
            .replace('\u2014', '-')
            .replace('\u2013', '-')
            .replace('\u2022', '*')
            .replace('\r', ' ')
            .replace('\n', ' ');
        StringBuilder sb = new StringBuilder(sanitized.length());
        for (int i = 0; i < sanitized.length(); i++) {
            char ch = sanitized.charAt(i);
            if (ch < 32 || ch > 126) {
                ch = ch <= 255 && ch >= 160 ? ch : ' ';
            }
            if (ch == '\\' || ch == '(' || ch == ')') {
                sb.append('\\');
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 3)) + "...";
    }

    private String fmt(float v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private static class PageCursor {
        private final List<StringBuilder> pages;
        private float y;

        PageCursor(List<StringBuilder> pages) {
            this.pages = pages;
            this.pages.add(new StringBuilder());
            this.y = PAGE_HEIGHT - 36f;
        }

        StringBuilder current() {
            return pages.get(pages.size() - 1);
        }

        void ensureSpace(float needed) {
            if (y - needed < 56f) {
                newPageIfAllowed();
            }
        }

        boolean newPageIfAllowed() {
            if (pages.size() >= MAX_PAGES) {
                return false;
            }
            pages.add(new StringBuilder());
            y = PAGE_HEIGHT - 44f;
            return true;
        }
    }
}
