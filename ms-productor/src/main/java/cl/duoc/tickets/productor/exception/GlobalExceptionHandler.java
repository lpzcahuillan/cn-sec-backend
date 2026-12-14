package cl.duoc.tickets.productor.exception;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.S3Exception;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(TicketNotFoundException.class)
	public ResponseEntity<Map<String, Object>> handleNotFound(TicketNotFoundException ex) {
		return buildError(HttpStatus.NOT_FOUND, "TICKET_NO_ENCONTRADO", ex.getMessage());
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex) {
		return buildError(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", ex.getMessage());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
		List<String> detalles = ex.getBindingResult().getFieldErrors().stream()
				.map(err -> err.getField() + ": " + err.getDefaultMessage())
				.toList();

		Map<String, Object> body = baseBody(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA",
				"Error de validacion en los datos enviados");
		body.put("detalles", detalles);
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
	}

	@ExceptionHandler(AmqpException.class)
	public ResponseEntity<Map<String, Object>> handleRabbitError(AmqpException ex) {
		log.error("Error publicando mensaje en RabbitMQ: {}", ex.getMessage(), ex);
		return buildError(HttpStatus.SERVICE_UNAVAILABLE, "ERROR_RABBITMQ",
				"No se pudo enviar el mensaje a RabbitMQ: " + ex.getMessage());
	}

	@ExceptionHandler(S3Exception.class)
	public ResponseEntity<Map<String, Object>> handleS3Error(S3Exception ex) {
		log.error("Error de AWS S3: {}", ex.getMessage(), ex);
		String awsMsg = ex.awsErrorDetails() != null ? ex.awsErrorDetails().errorMessage() : ex.getMessage();
		return buildError(HttpStatus.BAD_GATEWAY, "ERROR_AWS_S3",
				"Error al comunicarse con AWS S3 (" + awsMsg + ").");
	}

	@ExceptionHandler(SdkClientException.class)
	public ResponseEntity<Map<String, Object>> handleSdkClientError(SdkClientException ex) {
		log.error("Error de cliente AWS SDK: {}", ex.getMessage(), ex);
		return buildError(HttpStatus.SERVICE_UNAVAILABLE, "ERROR_CREDENCIALES_AWS",
				"No se pudo conectar con AWS S3: " + ex.getMessage());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
		log.error("Error interno inesperado: {}", ex.getMessage(), ex);
		return buildError(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", ex.getMessage());
	}

	private ResponseEntity<Map<String, Object>> buildError(HttpStatus status, String code, String message) {
		return ResponseEntity.status(status).body(baseBody(status, code, message));
	}

	private Map<String, Object> baseBody(HttpStatus status, String code, String message) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("timestamp", OffsetDateTime.now(ZoneId.of("America/Santiago")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
		body.put("status", status.value());
		body.put("error", code);
		body.put("mensaje", message);
		return body;
	}
}
