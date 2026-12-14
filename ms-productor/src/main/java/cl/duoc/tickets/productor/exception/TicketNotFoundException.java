package cl.duoc.tickets.productor.exception;

public class TicketNotFoundException extends RuntimeException {

	public TicketNotFoundException(String message) {
		super(message);
	}
}
