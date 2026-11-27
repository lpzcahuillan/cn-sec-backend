package cl.duoc.azuread.ejemplo.exception;

public class TicketNotFoundException extends RuntimeException {

	public TicketNotFoundException(String message) {
		super(message);
	}
}
