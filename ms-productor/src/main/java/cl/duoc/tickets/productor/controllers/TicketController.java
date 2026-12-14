package cl.duoc.tickets.productor.controllers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.duoc.tickets.productor.dto.DescargaTicketResult;
import cl.duoc.tickets.productor.dto.EstadisticasReporteResponse;
import cl.duoc.tickets.productor.dto.GenerarTicketRequest;
import cl.duoc.tickets.productor.dto.ModificarTicketRequest;
import cl.duoc.tickets.productor.dto.TicketGeneracionMessage;
import cl.duoc.tickets.productor.model.TicketEntity;
import cl.duoc.tickets.productor.service.TicketProducerService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tickets")
@CrossOrigin
public class TicketController {

	private final TicketProducerService ticketService;

	public TicketController(TicketProducerService ticketService) {
		this.ticketService = ticketService;
	}

	/**
	 * 1) Encolar generacion de ticket en RabbitMQ (MS Productor -> Cola principal -> MS Consumidor).
	 */
	@PostMapping("/generar")
	public ResponseEntity<Map<String, Object>> generarTicket(@Valid @RequestBody GenerarTicketRequest request) {
		TicketGeneracionMessage msg = ticketService.encolarGeneracionTicket(request);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", msg.isSimularError()
				? "Solicitud con simulacion de error enviada a RabbitMQ (el MS Consumidor la enviara a la DLQ)"
				: "Solicitud de generacion de ticket encolada en RabbitMQ para procesamiento asincrono por MS Consumidor");
		body.put("estado", "ENCOLADO");
		body.put("exchange", ticketService.getMainExchange());
		body.put("cola", ticketService.getMainQueue());
		body.put("routingKey", ticketService.getMainRoutingKey());
		body.put("ticketId", msg.getTicketId());
		body.put("codigoValidacion", msg.getCodigoValidacion());
		body.put("mensajeEncolado", msg);

		return ResponseEntity.status(HttpStatus.ACCEPTED).body(body);
	}

	/**
	 * Consulta todos los tickets persistidos en PostgreSQL por el MS Consumidor.
	 */
	@GetMapping
	public ResponseEntity<Map<String, Object>> listarTickets() {
		List<TicketEntity> tickets = ticketService.listarTodos();
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("total", tickets.size());
		body.put("tickets", tickets);
		return ResponseEntity.ok(body);
	}

	/**
	 * Consulta un ticket especifico en PostgreSQL por su ID.
	 */
	@GetMapping("/{id}")
	public ResponseEntity<TicketEntity> obtenerTicket(@PathVariable("id") String id) {
		return ResponseEntity.ok(ticketService.obtenerPorId(id));
	}

	/**
	 * 2) Sincronizar / re-subir ticket existente a AWS S3.
	 */
	@PostMapping("/{id}/subir-s3")
	public ResponseEntity<Map<String, Object>> subirTicketAS3(@PathVariable("id") String id) {
		TicketEntity ticket = ticketService.subirTicketAS3(id);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", "Ticket sincronizado exitosamente en AWS S3 y PostgreSQL");
		body.put("bucket", ticket.getS3Bucket());
		body.put("s3KeyPdf", ticket.getS3KeyPdf());
		body.put("s3KeyMetadata", ticket.getS3KeyMetadata());
		body.put("ticket", ticket);

		return ResponseEntity.ok(body);
	}

	/**
	 * 3) Descargar tickets por usuario o evento desde AWS S3 (PDF, ZIP o JSON).
	 */
	@GetMapping("/descargar")
	public ResponseEntity<?> descargarTickets(
			@RequestParam(name = "usuario", required = false) String usuario,
			@RequestParam(name = "evento", required = false) String evento,
			@RequestParam(name = "formato", required = false) String formato) {

		DescargaTicketResult result = ticketService.descargarTickets(usuario, evento, formato);

		if (MediaType.APPLICATION_JSON_VALUE.equals(result.getContentType())) {
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("total", result.getTickets().size());
			body.put("tickets", result.getTickets());
			return ResponseEntity.ok(body);
		}

		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.parseMediaType(result.getContentType()));
		headers.setContentDisposition(ContentDisposition.attachment().filename(result.getFilename()).build());
		headers.add("X-Tickets-Count", String.valueOf(result.getTickets().size()));
		headers.add("X-Ticket-Ids", result.getTickets().stream().map(TicketEntity::getId).collect(Collectors.joining(",")));

		return ResponseEntity.ok()
				.headers(headers)
				.body(result.getContent());
	}

	/**
	 * 4) Modificar detalles de un ticket existente (actualiza PostgreSQL y regenera PDF en S3).
	 */
	@PutMapping("/{id}")
	public ResponseEntity<Map<String, Object>> modificarTicket(
			@PathVariable("id") String id,
			@Valid @RequestBody ModificarTicketRequest request) {

		TicketEntity ticket = ticketService.modificarTicket(id, request);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", "Ticket modificado en PostgreSQL, PDF regenerado y actualizado en AWS S3");
		body.put("ticket", ticket);

		return ResponseEntity.ok(body);
	}

	/**
	 * 5) Eliminar ticket especifico (elimina de PostgreSQL y de AWS S3).
	 */
	@DeleteMapping("/{id}")
	public ResponseEntity<Map<String, Object>> eliminarTicket(@PathVariable("id") String id) {
		TicketEntity eliminado = ticketService.eliminarTicket(id);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", "Ticket eliminado exitosamente de PostgreSQL y AWS S3");
		body.put("ticketId", eliminado.getId());
		body.put("objetosEliminadosS3", List.of(eliminado.getS3KeyPdf(), eliminado.getS3KeyMetadata()));
		body.put("ticket", eliminado);

		return ResponseEntity.ok(body);
	}

	/**
	 * 6) Reportar estadisticas de ventas y reservas por evento desde PostgreSQL.
	 */
	@GetMapping("/estadisticas")
	public ResponseEntity<EstadisticasReporteResponse> reportarEstadisticas(
			@RequestParam(name = "evento", required = false) String evento) {
		return ResponseEntity.ok(ticketService.obtenerEstadisticas(evento));
	}
}
