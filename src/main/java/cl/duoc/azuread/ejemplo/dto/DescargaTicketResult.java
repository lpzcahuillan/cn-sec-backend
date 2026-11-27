package cl.duoc.azuread.ejemplo.dto;

import java.util.List;

import cl.duoc.azuread.ejemplo.model.Ticket;

public class DescargaTicketResult {

	private final byte[] content;
	private final String contentType;
	private final String filename;
	private final List<Ticket> tickets;

	public DescargaTicketResult(byte[] content, String contentType, String filename, List<Ticket> tickets) {
		this.content = content;
		this.contentType = contentType;
		this.filename = filename;
		this.tickets = tickets;
	}

	public byte[] getContent() {
		return content;
	}

	public String getContentType() {
		return contentType;
	}

	public String getFilename() {
		return filename;
	}

	public List<Ticket> getTickets() {
		return tickets;
	}
}
