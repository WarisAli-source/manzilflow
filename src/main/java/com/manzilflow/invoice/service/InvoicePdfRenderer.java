package com.manzilflow.invoice.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.manzilflow.company.entity.Company;
import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.stereotype.Component;

@Component
public class InvoicePdfRenderer {

    private static final Color NAVY = new Color(17, 38, 71);
    private static final Font TITLE = new Font(Font.HELVETICA, 20, Font.BOLD, NAVY);
    private static final Font BOLD = new Font(Font.HELVETICA, 10, Font.BOLD);
    private static final Font NORMAL = new Font(Font.HELVETICA, 10);

    public byte[] render(Invoice invoice, BigDecimal paid) {
        return render(invoice, paid, null);
    }

    public byte[] render(Invoice invoice, BigDecimal paid, byte[] logo) {
        Company company = invoice.getCompany();
        Shipment shipment = invoice.getShipment();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        PdfWriter.getInstance(document, output);
        document.open();
        Color accent = NAVY;
        if (company.getBrandColor() != null) {
            accent = Color.decode(company.getBrandColor());
        }
        if (logo != null) {
            try {
                com.lowagie.text.Image image = com.lowagie.text.Image.getInstance(logo);
                image.scaleToFit(120, 60);
                document.add(image);
            } catch (Exception ignored) {
                // A bad logo should never block an invoice.
            }
        }
        document.add(new Paragraph(company.getName(), new Font(Font.HELVETICA, 20, Font.BOLD, accent)));
        document.add(new Paragraph(lines(company.getAddress(), company.getPhone(),
                company.getEmail(), label("GSTIN", company.getGstNumber())), NORMAL));
        document.add(spaced("Invoice " + invoice.getInvoiceNumber(), TITLE));
        document.add(new Paragraph(lines(
                "Invoice date: " + invoice.getInvoiceDate(),
                "Due date: " + invoice.getDueDate(),
                "Payment status: " + invoice.getPaymentStatus().name().replace('_', ' ')), NORMAL));
        document.add(spaced("Bill to", BOLD));
        document.add(new Paragraph(lines(shipment.getCustomerName(), shipment.getCustomerPhone(),
                shipment.getCustomerEmail()), NORMAL));
        document.add(spaced("Shipment " + shipment.getShipmentNumber(), BOLD));
        document.add(new Paragraph(lines(
                "From: " + shipment.getPickupAddress(),
                "To: " + shipment.getDeliveryAddress(),
                "Weight: " + shipment.getWeight().toPlainString()), NORMAL));

        PdfPTable table = new PdfPTable(new float[] {3, 2});
        table.setWidthPercentage(100);
        table.setSpacingBefore(18);
        String currency = invoice.getCurrencyCode();
        row(table, "Freight charges", currency, invoice.getAmount(), NORMAL);
        String taxLabel = invoice.getTaxRate() == null
                ? "Tax" : "Tax (" + invoice.getTaxRate().toPlainString() + "%)";
        row(table, taxLabel, currency, invoice.getTax(), NORMAL);
        row(table, "Total", currency, invoice.getTotalAmount(), BOLD);
        row(table, "Paid", currency, paid, NORMAL);
        row(table, "Balance due", currency,
                invoice.getTotalAmount().subtract(paid).max(BigDecimal.ZERO), BOLD);
        document.add(table);
        document.close();
        return output.toByteArray();
    }

    private Paragraph spaced(String text, Font font) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingBefore(14);
        return paragraph;
    }

    private void row(PdfPTable table, String name, String currency, BigDecimal value, Font font) {
        PdfPCell left = new PdfPCell(new Phrase(name, font));
        PdfPCell right = new PdfPCell(new Phrase(currency + " " + value.setScale(2), font));
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        left.setPadding(6);
        right.setPadding(6);
        table.addCell(left);
        table.addCell(right);
    }

    private String label(String name, String value) {
        return value == null || value.isBlank() ? null : name + ": " + value;
    }

    private String lines(String... values) {
        StringBuilder text = new StringBuilder();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                text.append(value);
            }
        }
        return text.toString();
    }
}
