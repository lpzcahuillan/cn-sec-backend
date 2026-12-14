package cl.duoc.tickets.productor.dto;

import java.util.List;

import cl.duoc.tickets.productor.model.TicketEntity;

public class DescargaTicketResult {

	private final byte[] content;
	private final String contentType;
	private final String filename;
	private final List<TicketEntity> tickets;

	public DescargaTicketResult(byte[] content, String contentType, String filename, List<TicketEntity> tickets) {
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

	public List<TicketEntity> getTickets() {
		return tickets;
	}
}
