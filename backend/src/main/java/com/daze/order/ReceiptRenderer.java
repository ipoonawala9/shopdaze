package com.daze.order;

import com.daze.common.Money;
import com.daze.order.dto.OrderDetail;
import com.daze.settings.BusinessSettings;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

/**
 * A simple A4 receipt. Dazé isn't GST-registered, so it's titled "receipt", shows no tax lines,
 * and refuses to render once GST is switched on (a tax invoice has legal requirements this doesn't meet).
 */
@Component
public class ReceiptRenderer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH).withZone(ZoneId.of("Asia/Kolkata"));
    private static final Color PINK = new Color(194, 69, 126);
    private static final Color MUTED = new Color(117, 104, 109);
    private static final Color LINE = new Color(239, 214, 224);
    private static final byte[] REGULAR = load("fonts/NotoSans-Regular.ttf");
    private static final byte[] BOLD = load("fonts/NotoSans-Bold.ttf");

    public byte[] render(OrderDetail order, BusinessSettings business, String contactEmail) {
        if (business.gstEnabled()) {
            throw new UnsupportedOperationException("GST invoices arrive with GST registration");
        }
        try {
            BaseFont regular = BaseFont.createFont("NotoSans-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, REGULAR, null);
            BaseFont bold = BaseFont.createFont("NotoSans-Bold.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, BOLD, null);
            Font body = new Font(regular, 10);
            Font small = new Font(regular, 9, Font.NORMAL, MUTED);
            Font strong = new Font(bold, 10);
            Font brand = new Font(bold, 26, Font.NORMAL, PINK);
            Font title = new Font(bold, 14);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 48, 48, 48, 48);
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Dazé receipt " + order.number());
            doc.open();

            Paragraph header = new Paragraph();
            header.add(new Chunk("Dazé", brand));
            header.add(new Chunk("™", new Font(bold, 10, Font.NORMAL, PINK)).setTextRise(14));
            doc.add(header);
            Paragraph company = new Paragraph(business.legalName(), small);
            if (business.registeredAddress() != null && !business.registeredAddress().isBlank()) {
                company.add(new Chunk("\n" + business.registeredAddress(), small));
            }
            doc.add(company);

            Paragraph heading = new Paragraph("receipt", title);
            heading.setSpacingBefore(18);
            heading.setSpacingAfter(8);
            doc.add(heading);

            PdfPTable meta = table(new float[] {1, 2});
            metaRow(meta, "order", order.number(), small, body);
            metaRow(meta, "date", DATE.format(order.paidAt() != null ? order.paidAt() : order.createdAt()), small, body);
            if (order.paymentReference() != null) {
                metaRow(meta, "payment reference", order.paymentReference(), small, body);
            }
            metaRow(meta, "email", contactEmail, small, body);
            doc.add(meta);

            OrderDetail.Address a = order.shipTo();
            PdfPTable blocks = table(new float[] {1, 1});
            blocks.setSpacingBefore(14);
            blocks.addCell(block("ship to", a.name() + "\n" + a.line1() + (a.line2() == null ? "" : ", " + a.line2()) + "\n"
                    + a.city() + ", " + a.state() + " " + a.pincode() + "\n" + a.phone(), small, body));
            blocks.addCell(block("packed for", order.packagingName(), small, body));
            doc.add(blocks);

            PdfPTable items = table(new float[] {4, 1, 1, 1.6f, 1.6f});
            items.setSpacingBefore(18);
            for (String h : new String[] {"item", "size", "qty", "price", "total"}) {
                PdfPCell cell = cell(h, small, h.equals("price") || h.equals("total") ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
                cell.setBorder(Rectangle.BOTTOM);
                cell.setBorderColor(LINE);
                items.addCell(cell);
            }
            for (OrderDetail.Item item : order.items()) {
                items.addCell(cell(item.name(), body, Element.ALIGN_LEFT));
                items.addCell(cell(item.size(), body, Element.ALIGN_LEFT));
                items.addCell(cell(String.valueOf(item.qty()), body, Element.ALIGN_LEFT));
                items.addCell(cell(Money.format(item.unitPrice()), body, Element.ALIGN_RIGHT));
                items.addCell(cell(Money.format(item.lineTotal()), body, Element.ALIGN_RIGHT));
            }
            doc.add(items);

            PdfPTable totals = table(new float[] {4, 1.6f});
            totals.setSpacingBefore(8);
            totalRow(totals, "subtotal", Money.format(order.subtotal()), body);
            totalRow(totals, "delivery (" + order.shippingMethod().toLowerCase(Locale.ROOT) + ")", Money.format(order.shipping()), body);
            totalRow(totals, "total", Money.format(order.total()), strong);
            doc.add(totals);

            Paragraph note = new Paragraph("prices are inclusive of all charges", small);
            note.setSpacingBefore(6);
            note.setAlignment(Element.ALIGN_RIGHT);
            doc.add(note);

            Paragraph footer = new Paragraph("thank you for shopping with dazé · hey.shopdaze@gmail.com", small);
            footer.setSpacingBefore(36);
            footer.setAlignment(Element.ALIGN_CENTER);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static PdfPTable table(float[] widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        return t;
    }

    private static PdfPCell cell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPaddingTop(5);
        c.setPaddingBottom(5);
        c.setHorizontalAlignment(align);
        return c;
    }

    private static void metaRow(PdfPTable t, String label, String value, Font labelFont, Font valueFont) {
        t.addCell(cell(label, labelFont, Element.ALIGN_LEFT));
        t.addCell(cell(value, valueFont, Element.ALIGN_LEFT));
    }

    private static PdfPCell block(String label, String text, Font labelFont, Font bodyFont) {
        Phrase p = new Phrase();
        p.add(new Chunk(label + "\n", labelFont));
        p.add(new Chunk(text, bodyFont));
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.NO_BORDER);
        return c;
    }

    private static void totalRow(PdfPTable t, String label, String value, Font font) {
        t.addCell(cell(label, font, Element.ALIGN_RIGHT));
        t.addCell(cell(value, font, Element.ALIGN_RIGHT));
    }

    private static byte[] load(String path) {
        try (InputStream in = ReceiptRenderer.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing font " + path);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
