package cl.duoc.azuread.ejemplo.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import cl.duoc.azuread.ejemplo.model.Ticket;

@Component
public class TicketPdfGenerator {

	private static final Color COLOR_PRIMARY = new Color(20, 40, 80);
	private static final Color COLOR_ACCENT = new Color(0, 145, 195);
	private static final Color COLOR_LIGHT_BG = new Color(242, 246, 252);
	private static final Color COLOR_BORDER = new Color(205, 215, 230);
	private static final Color COLOR_TEXT_DARK = new Color(30, 35, 45);
	private static final Color COLOR_TEXT_MUTED = new Color(100, 110, 125);

	public byte[] generarPdf(Ticket ticket) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Document document = new Document(PageSize.A5.rotate(), 28, 28, 24, 24);
			PdfWriter.getInstance(document, out);
			document.open();

			// Encabezado estilo entrada oficial
			PdfPTable headerTable = new PdfPTable(1);
			headerTable.setWidthPercentage(100);
			headerTable.setSpacingAfter(12f);

			Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, COLOR_ACCENT);
			Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, Color.WHITE);
			Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, new Color(220, 230, 245));

			PdfPCell headerCell = new PdfPCell();
			headerCell.setBackgroundColor(COLOR_PRIMARY);
			headerCell.setBorder(Rectangle.NO_BORDER);
			headerCell.setPadding(14f);

			Paragraph brandP = new Paragraph("EVENTTICKET CLOUD  |  ENTRADA OFICIAL", brandFont);
			brandP.setSpacingAfter(4f);
			headerCell.addElement(brandP);

			Paragraph eventP = new Paragraph(safe(ticket.getEvento()), titleFont);
			eventP.setSpacingAfter(4f);
			headerCell.addElement(eventP);

			Paragraph venueP = new Paragraph(
					"Lugar: " + safe(ticket.getLugar()) + "   |   Fecha del evento: " + safe(ticket.getFechaEvento()),
					subtitleFont);
			headerCell.addElement(venueP);

			headerTable.addCell(headerCell);
			document.add(headerTable);

			// Tabla principal con detalles del ticket
			PdfPTable detailsTable = new PdfPTable(new float[] { 1.3f, 2.2f, 1.3f, 2.2f });
			detailsTable.setWidthPercentage(100);
			detailsTable.setSpacingAfter(12f);

			NumberFormat clpFormat = NumberFormat.getNumberInstance(new Locale("es", "CL"));
			String precioUnitarioStr = "$" + clpFormat.format(ticket.getPrecioUnitario()) + " CLP";
			String precioTotalStr = "$" + clpFormat.format(ticket.getPrecioTotal()) + " CLP";

			addFieldPair(detailsTable, "ID Ticket:", safe(ticket.getId()), "Estado:", safe(ticket.getEstado()));
			addFieldPair(detailsTable, "Asistente:", safe(ticket.getUsuario()), "Correo:", safe(ticket.getCorreoUsuario()));
			addFieldPair(detailsTable, "Categoria:", safe(ticket.getCategoria()), "Asiento:", safe(ticket.getAsiento()));
			addFieldPair(detailsTable, "Cantidad:", String.valueOf(ticket.getCantidad()) + " entrada(s)", "Precio Unit.:",
					precioUnitarioStr);
			addFieldPair(detailsTable, "Total Pagado:", precioTotalStr, "Emitido:", safe(ticket.getFechaCreacion()));

			document.add(detailsTable);

			// Caja de código de validación en puerta
			PdfPTable codeBox = new PdfPTable(1);
			codeBox.setWidthPercentage(100);
			codeBox.setSpacingAfter(8f);

			PdfPCell codeCell = new PdfPCell();
			codeCell.setBackgroundColor(COLOR_LIGHT_BG);
			codeCell.setBorderColor(COLOR_ACCENT);
			codeCell.setBorderWidth(1.5f);
			codeCell.setPadding(10f);
			codeCell.setHorizontalAlignment(Element.ALIGN_CENTER);

			Font labelCodeFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, COLOR_TEXT_MUTED);
			Font valueCodeFont = FontFactory.getFont(FontFactory.COURIER_BOLD, 14, COLOR_PRIMARY);

			Paragraph codeLabel = new Paragraph("CODIGO DE VALIDACION EN ACCESO", labelCodeFont);
			codeLabel.setAlignment(Element.ALIGN_CENTER);
			codeLabel.setSpacingAfter(3f);
			codeCell.addElement(codeLabel);

			Paragraph codeVal = new Paragraph(safe(ticket.getCodigoValidacion()), valueCodeFont);
			codeVal.setAlignment(Element.ALIGN_CENTER);
			codeCell.addElement(codeVal);

			codeBox.addCell(codeCell);
			document.add(codeBox);

			// Pie de página con trazabilidad cloud
			Font footerFont = FontFactory.getFont(FontFactory.HELVETICA, 8, COLOR_TEXT_MUTED);
			Paragraph footer = new Paragraph(
					"Presenta este ticket impreso o digital al ingreso. Ultima actualizacion: "
							+ safe(ticket.getFechaActualizacion()) + "  |  Objeto S3: "
							+ (ticket.getS3KeyPdf() != null ? ticket.getS3KeyPdf() : "pendiente-subida"),
					footerFont);
			footer.setAlignment(Element.ALIGN_CENTER);
			document.add(footer);

			document.close();
			return out.toByteArray();
		} catch (Exception ex) {
			throw new IllegalStateException("Error al generar el PDF del ticket " + ticket.getId(), ex);
		}
	}

	private void addFieldPair(PdfPTable table, String label1, String val1, String label2, String val2) {
		Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, COLOR_TEXT_MUTED);
		Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, COLOR_TEXT_DARK);

		table.addCell(createCell(label1, labelFont, COLOR_LIGHT_BG));
		table.addCell(createCell(val1, valueFont, Color.WHITE));
		table.addCell(createCell(label2, labelFont, COLOR_LIGHT_BG));
		table.addCell(createCell(val2, valueFont, Color.WHITE));
	}

	private PdfPCell createCell(String text, Font font, Color bgColor) {
		PdfPCell cell = new PdfPCell(new Phrase(text, font));
		cell.setBackgroundColor(bgColor);
		cell.setBorderColor(COLOR_BORDER);
		cell.setPadding(6f);
		return cell;
	}

	private String safe(String value) {
		return value == null || value.isBlank() ? "N/A" : value;
	}

	public static String slugify(String input) {
		if (input == null || input.isBlank()) {
			return "sin-dato";
		}
		String normalized = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
				.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
		String slug = normalized.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "-")
				.replaceAll("^-+|-+$", "");
		return slug.isEmpty() ? "sin-dato" : slug;
	}
}
