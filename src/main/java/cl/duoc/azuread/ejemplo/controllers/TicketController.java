package cl.duoc.azuread.ejemplo.controllers;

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

import cl.duoc.azuread.ejemplo.dto.DescargaTicketResult;
import cl.duoc.azuread.ejemplo.dto.EstadisticasReporteResponse;
import cl.duoc.azuread.ejemplo.dto.GenerarTicketRequest;
import cl.duoc.azuread.ejemplo.dto.ModificarTicketRequest;
import cl.duoc.azuread.ejemplo.model.Ticket;
import cl.duoc.azuread.ejemplo.service.TicketService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tickets")
@CrossOrigin
public class TicketController {

	private final TicketService ticketService;

	public TicketController(TicketService ticketService) {
		this.ticketService = ticketService;
	}

	/**
	 * 1) Generar ticket de evento (crea registro y archivo PDF real).
	 */
	@PostMapping("/generar")
	public ResponseEntity<Map<String, Object>> generarTicket(@Valid @RequestBody GenerarTicketRequest request) {
		Ticket ticket = ticketService.generarTicket(request);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", ticket.isEnS3()
				? "Ticket generado y subido exitosamente a AWS S3"
				: "Ticket PDF generado localmente. Usa POST /api/tickets/" + ticket.getId()
						+ "/subir-s3 para almacenarlo en AWS S3");
		body.put("ticket", ticket);

		return ResponseEntity.status(HttpStatus.CREATED).body(body);
	}

	/**
	 * 2) Subir ticket generado a AWS S3 (PDF + metadata JSON).
	 */
	@PostMapping("/{id}/subir-s3")
	public ResponseEntity<Map<String, Object>> subirTicketAS3(@PathVariable("id") String id) {
		Ticket ticket = ticketService.subirTicketAS3(id);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", "Ticket subido exitosamente a AWS S3");
		body.put("bucket", ticket.getS3Bucket());
		body.put("s3KeyPdf", ticket.getS3KeyPdf());
		body.put("s3KeyMetadata", ticket.getS3KeyMetadata());
		body.put("ticket", ticket);

		return ResponseEntity.ok(body);
	}

	/**
	 * 3) Descargar tickets por usuario o evento desde AWS S3.
	 *    - 1 coincidencia: devuelve el archivo PDF directamente (application/pdf).
	 *    - Multiples coincidencias (o formato=zip): devuelve archivo ZIP con todos los PDFs.
	 *    - formato=json: devuelve el listado JSON de tickets encontrados en S3.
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
		headers.add("X-Ticket-Ids", result.getTickets().stream().map(Ticket::getId).collect(Collectors.joining(",")));

		return ResponseEntity.ok()
				.headers(headers)
				.body(result.getContent());
	}

	/**
	 * 4) Modificar detalles de un ticket existente (regenera PDF y actualiza objetos en S3).
	 */
	@PutMapping("/{id}")
	public ResponseEntity<Map<String, Object>> modificarTicket(
			@PathVariable("id") String id,
			@Valid @RequestBody ModificarTicketRequest request) {

		Ticket ticket = ticketService.modificarTicket(id, request);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", ticket.isEnS3()
				? "Ticket modificado, PDF regenerado y actualizado en AWS S3"
				: "Ticket modificado localmente (aun pendiente de subida a S3)");
		body.put("ticket", ticket);

		return ResponseEntity.ok(body);
	}

	/**
	 * 5) Eliminar un ticket especifico (elimina PDF y metadata JSON de S3).
	 */
	@DeleteMapping("/{id}")
	public ResponseEntity<Map<String, Object>> eliminarTicket(@PathVariable("id") String id) {
		Ticket eliminado = ticketService.eliminarTicket(id);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("mensaje", "Ticket eliminado exitosamente");
		body.put("ticketId", eliminado.getId());
		body.put("eliminadoDeS3", eliminado.isEnS3());
		body.put("objetosEliminadosS3", eliminado.isEnS3()
				? List.of(eliminado.getS3KeyPdf(), eliminado.getS3KeyMetadata())
				: List.of());
		body.put("ticket", eliminado);

		return ResponseEntity.ok(body);
	}

	/**
	 * 6) Reportar estadisticas de ventas y reservas por evento desde S3.
	 */
	@GetMapping("/estadisticas")
	public ResponseEntity<EstadisticasReporteResponse> reportarEstadisticas(
			@RequestParam(name = "evento", required = false) String evento) {
		return ResponseEntity.ok(ticketService.obtenerEstadisticas(evento));
	}
}
