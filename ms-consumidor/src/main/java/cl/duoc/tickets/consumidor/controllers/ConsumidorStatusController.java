package cl.duoc.tickets.consumidor.controllers;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.duoc.tickets.consumidor.listener.TicketConsumerListener;
import cl.duoc.tickets.consumidor.repository.TicketRepository;

@RestController
@RequestMapping("/api/consumidor")
public class ConsumidorStatusController {

	private final TicketConsumerListener listener;
	private final TicketRepository ticketRepository;
	private final String mainQueue;
	private final String dlqQueue;

	public ConsumidorStatusController(
			TicketConsumerListener listener,
			TicketRepository ticketRepository,
			@Value("${app.rabbitmq.queue.main:tickets.generar.queue}") String mainQueue,
			@Value("${app.rabbitmq.queue.dlq:tickets.dlq.queue}") String dlqQueue) {
		this.listener = listener;
		this.ticketRepository = ticketRepository;
		this.mainQueue = mainQueue;
		this.dlqQueue = dlqQueue;
	}

	@GetMapping("/status")
	public ResponseEntity<Map<String, Object>> status() {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("servicio", "ms-consumidor");
		body.put("estado", "ACTIVO");
		body.put("colaPrincipal", mainQueue);
		body.put("colaDlq", dlqQueue);
		body.put("mensajesProcesadosOk", listener.getMensajesProcesados());
		body.put("mensajesEnviadosADlq", listener.getMensajesEnviadosADlq());
		body.put("totalTicketsEnBaseDatos", ticketRepository.count());
		body.put("ultimoTicketProcesado", listener.getUltimoTicketProcesado());
		body.put("ultimoErrorDlq", listener.getUltimoError());
		return ResponseEntity.ok(body);
	}
}
