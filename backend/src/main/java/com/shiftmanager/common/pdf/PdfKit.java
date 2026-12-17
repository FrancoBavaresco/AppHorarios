package com.shiftmanager.common.pdf;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.text.Normalizer;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Base común de los reportes PDF (OpenPDF): página A4, encabezado con título y subtítulo, pie con número de página y
 * fecha de generación, y ayudas para tablas. Fuentes estándar (Helvetica, Cp1252: cubre los acentos del español).
 */
public final class PdfKit {
    public static final Color HEADER_BG = new Color(0xe2, 0xe8, 0xf0);
    public static final Color WEEKEND_BG = new Color(0xcb, 0xd5, 0xe1);
    public static final Color MUTED = new Color(0x64, 0x74, 0x8b);
    public static final Color BORDER = new Color(0xcb, 0xd5, 0xe1);
    public static final Color WARN_BG = new Color(0xfe, 0xf3, 0xc7);
    public static final Color VACANT_BG = new Color(0xfe, 0xca, 0xca);

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private PdfKit() {}

    public record PdfFile(String fileName, byte[] content) {}

    /** Arma un documento y devuelve sus bytes. */
    public static byte[] render(boolean landscape, String title, String subtitle, ZoneId zone, Consumer<Document> body) {
        Rectangle size = landscape ? PageSize.A4.rotate() : PageSize.A4;
        Document doc = new Document(size, 28, 28, 34, 34);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        String stamp = "Shift Manager · generado el " + ZonedDateTime.now(zone).format(STAMP);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter w, Document d) {
                PdfContentByte cb = w.getDirectContent();
                ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase(stamp, font(7, false, MUTED)),
                        d.left(), d.bottom() - 18, 0);
                ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Página " + w.getPageNumber(), font(7, false, MUTED)),
                        d.right(), d.bottom() - 18, 0);
            }
        });
        doc.addTitle(title);
        doc.addCreator("Shift Manager");
        doc.open();
        Paragraph t = new Paragraph(title, font(14, true, Color.BLACK));
        doc.add(t);
        if (subtitle != null) {
            Paragraph s = new Paragraph(subtitle, font(8.5f, false, MUTED));
            s.setSpacingAfter(8);
            doc.add(s);
        }
        body.accept(doc);
        doc.close();
        return out.toByteArray();
    }

    public static Font font(float size, boolean bold, Color color) {
        return FontFactory.getFont(FontFactory.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED, size,
                bold ? Font.BOLD : Font.NORMAL, color);
    }

    public static PdfPTable table(float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        t.setSpacingBefore(4);
        t.setSpacingAfter(10);
        return t;
    }

    public static PdfPCell cell(String text, Font f, Color bg, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text == null ? "" : text, f));
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setBorderColor(BORDER);
        c.setBorderWidth(0.5f);
        c.setPadding(3);
        if (bg != null) c.setBackgroundColor(bg);
        return c;
    }

    public static void header(PdfPTable t, float size, String... names) {
        for (String n : names) t.addCell(cell(n, font(size, true, Color.BLACK), HEADER_BG, Element.ALIGN_CENTER));
    }

    public static Paragraph section(String text) {
        Paragraph p = new Paragraph(text, font(10.5f, true, Color.BLACK));
        p.setSpacingBefore(6);
        return p;
    }

    public static String num(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r).replace('.', ',');
    }

    public static String signed(double v) {
        return (v > 0 ? "+" : "") + num(v);
    }

    public static Color hex(String hex) {
        return new Color(Integer.parseInt(hex.substring(1), 16));
    }

    /** Mezcla el color con blanco para que el texto se lea bien encima. */
    public static Color lighten(String hex) {
        Color c = hex(hex);
        return new Color((int) (c.getRed() * 0.35 + 255 * 0.65), (int) (c.getGreen() * 0.35 + 255 * 0.65),
                (int) (c.getBlue() * 0.35 + 255 * 0.65));
    }

    public static String slug(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }
}
