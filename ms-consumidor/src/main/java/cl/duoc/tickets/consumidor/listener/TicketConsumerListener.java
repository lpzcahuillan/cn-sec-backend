package cl.duoc.tickets.consumidor.listener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import cl.duoc.tickets.consumidor.dto.TicketGeneracionMessage;
import cl.duoc.tickets.consumidor.model.TicketEntity;
import cl.duoc.tickets.consumidor.repository.TicketRepository;
import cl.duoc.tickets.consumidor.service.S3StorageService;
import cl.duoc.tickets.consumidor.service.TicketPdfGenerator;

@Component
public class TicketConsumerListener {

	private static final Logger log = LoggerFactory.getLogger(TicketConsumerListener.class);
	private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
	private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

	private final TicketPdfGenerator pdfGenerator;
	private final S3StorageService s3StorageService;
	private final TicketRepository ticketRepository;

	private final AtomicLong mensajesProcesados = new AtomicLong(0);
	private final AtomicLong mensajesEnviadosADlq = new AtomicLong(0);
	private volatile String ultimoTicketProcesado;
	private volatile String ultimoError;

	public TicketConsumerListener(TicketPdfGenerator pdfGenerator, S3StorageService s3StorageService,
			TicketRepository ticketRepository) {
		this.pdfGenerator = pdfGenerator;
		this.s3StorageService = s3StorageService;
		this.ticketRepository = ticketRepository;
	}

	/**
	 * Consume mensajes desde la cola principal (tickets.generar.queue):
	 * 1. Valida el mensaje.
	 * 2. Genera el archivo PDF real del ticket.
	 * 3. Almacena PDF + metadata JSON en AWS S3.
	 * 4. Guarda el registro en PostgreSQL.
	 *
	 * Si ocurre cualquier error (real o simulado), rechaza sin requeue (AmqpRejectAndDontRequeueException)
	 * para que RabbitMQ enrute automaticamente el mensaje hacia la DLQ (tickets.dlq.queue).
	 */
	@RabbitListener(queues = "${app.rabbitmq.queue.main:tickets.generar.queue}")
	public void procesarGeneracionTicket(TicketGeneracionMessage message) {
		String ticketId = (message != null && message.getTicketId() != null) ? message.getTicketId() : "DESCONOCIDO";
		log.info("[MS-CONSUMIDOR] Mensaje recibido desde cola principal: ticketId={}, evento={}",
				ticketId, message != null ? message.getEvento() : null);

		TicketEntity entity = null;
		boolean subidoAS3 = false;

		try {
			validarMensaje(message);

			String tipoSimulado = message.getTipoErrorSimulado() != null
					? message.getTipoErrorSimulado().trim().toUpperCase(Locale.ROOT)
					: "PROCESAMIENTO";

			// Error simulado por palabra clave en el evento o bandera simularError=true
			boolean forzarErrorPorNombre = message.getEvento().toUpperCase(Locale.ROOT).contains("ERROR_DLQ");
			if ((message.isSimularError() || forzarErrorPorNombre)
					&& !"S3".equals(tipoSimulado) && !"BD".equals(tipoSimulado)) {
				throw new IllegalStateException("Error simulado en procesamiento de ticket '" + ticketId
						+ "' (prueba de enrutamiento a Dead Letter Queue)");
			}

			entity = construirEntidad(message);

			// 1) Generar PDF real del ticket
			byte[] pdfBytes = pdfGenerator.generarPdf(entity);
			entity.setTamanoPdfBytes((long) pdfBytes.length);

			// 2) Subir PDF + metadata a AWS S3
			if (message.isSimularError() && "S3".equals(tipoSimulado)) {
				throw new IllegalStateException("Error simulado al subir archivo PDF a AWS S3 para ticket " + ticketId);
			}
			s3StorageService.subirTicket(entity, pdfBytes);
			subidoAS3 = true;

			// 3) Guardar informacion del ticket en Base de Datos (PostgreSQL)
			if (message.isSimularError() && "BD".equals(tipoSimulado)) {
				throw new IllegalStateException(
						"Error simulado al guardar ticket " + ticketId + " en base de datos PostgreSQL");
			}
			ticketRepository.save(entity);

			mensajesProcesados.incrementAndGet();
			ultimoTicketProcesado = entity.getId();
			log.info("[MS-CONSUMIDOR] Ticket {} procesado OK: PDF subido a S3 ({}) y guardado en PostgreSQL.",
					entity.getId(), entity.getS3KeyPdf());

		} catch (Exception ex) {
			// Consistencia: si S3 alcanzo a subir pero fallo el guardado en BD, limpiamos S3
			if (subidoAS3 && entity != null) {
				log.warn("[MS-CONSUMIDOR] Fallo posterior a S3 para {}; ejecutando rollback de objetos en S3.", ticketId);
				s3StorageService.eliminarTicket(entity);
			}

			mensajesEnviadosADlq.incrementAndGet();
			ultimoError = ticketId + ": " + ex.getMessage();
			log.error("[MS-CONSUMIDOR] ERROR procesando ticket {}. Rechazando sin requeue -> enviando a DLQ (tickets.dlq.queue). Causa: {}",
					ticketId, ex.getMessage());

			// Al lanzar AmqpRejectAndDontRequeueException, RabbitMQ envia el mensaje al DLX -> tickets.dlq.queue
			throw new AmqpRejectAndDontRequeueException(
					"Fallo al procesar ticket " + ticketId + " -> enviado a DLQ: " + ex.getMessage(), ex);
		}
	}

	private void validarMensaje(TicketGeneracionMessage msg) {
		if (msg == null) {
			throw new IllegalArgumentException("El mensaje recibido desde RabbitMQ es nulo");
		}
		if (msg.getEvento() == null || msg.getEvento().isBlank()) {
			throw new IllegalArgumentException("El mensaje no contiene un 'evento' valido");
		}
		if (msg.getUsuario() == null || msg.getUsuario().isBlank()) {
			throw new IllegalArgumentException("El mensaje no contiene un 'usuario' valido");
		}
		if (msg.getPrecioUnitario() == null || msg.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("El precioUnitario debe ser mayor a 0");
		}
		if (msg.getCantidad() == null || msg.getCantidad() < 1) {
			throw new IllegalArgumentException("La cantidad de entradas debe ser al menos 1");
		}
	}

	private TicketEntity construirEntidad(TicketGeneracionMessage msg) {
		String now = OffsetDateTime.now(ZONA_CHILE).format(ISO_FORMATTER);
		String ticketId = (msg.getTicketId() != null && !msg.getTicketId().isBlank())
				? msg.getTicketId().trim()
				: "TKT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
		String codigoValidacion = (msg.getCodigoValidacion() != null && !msg.getCodigoValidacion().isBlank())
				? msg.getCodigoValidacion().trim()
				: "VAL-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);

		String evento = msg.getEvento().trim();
		String usuario = msg.getUsuario().trim();
		String eventoSlug = (msg.getEventoSlug() != null && !msg.getEventoSlug().isBlank())
				? msg.getEventoSlug()
				: TicketPdfGenerator.slugify(evento);
		String usuarioSlug = (msg.getUsuarioSlug() != null && !msg.getUsuarioSlug().isBlank())
				? msg.getUsuarioSlug()
				: TicketPdfGenerator.slugify(usuario);

		BigDecimal precioUnitario = msg.getPrecioUnitario().setScale(2, RoundingMode.HALF_UP);
		BigDecimal precioTotal = (msg.getPrecioTotal() != null)
				? msg.getPrecioTotal().setScale(2, RoundingMode.HALF_UP)
				: precioUnitario.multiply(BigDecimal.valueOf(msg.getCantidad())).setScale(2, RoundingMode.HALF_UP);

		TicketEntity entity = new TicketEntity();
		entity.setId(ticketId);
		entity.setCodigoValidacion(codigoValidacion);
		entity.setEvento(evento);
		entity.setEventoSlug(eventoSlug);
		entity.setUsuario(usuario);
		entity.setUsuarioSlug(usuarioSlug);
		entity.setCorreoUsuario(msg.getCorreoUsuario() != null ? msg.getCorreoUsuario() : usuarioSlug + "@eventticket.cl");
		entity.setLugar(msg.getLugar() != null && !msg.getLugar().isBlank() ? msg.getLugar().trim() : "Por confirmar");
		entity.setFechaEvento(msg.getFechaEvento() != null && !msg.getFechaEvento().isBlank() ? msg.getFechaEvento().trim() : now);
		entity.setCategoria(msg.getCategoria() != null && !msg.getCategoria().isBlank()
				? msg.getCategoria().trim().toUpperCase(Locale.ROOT)
				: "GENERAL");
		entity.setAsiento(msg.getAsiento() != null && !msg.getAsiento().isBlank()
				? msg.getAsiento().trim().toUpperCase(Locale.ROOT)
				: "SIN-ASIGNAR");
		entity.setCantidad(msg.getCantidad());
		entity.setPrecioUnitario(precioUnitario);
		entity.setPrecioTotal(precioTotal);
		entity.setEstado("CONFIRMADO");
		entity.setEnS3(true);
		entity.setS3Bucket(s3StorageService.getBucketName());
		entity.setS3KeyPdf("tickets/" + eventoSlug + "/" + usuarioSlug + "/" + ticketId + ".pdf");
		entity.setS3KeyMetadata("metadata/" + ticketId + ".json");
		entity.setFechaCreacion(msg.getFechaSolicitud() != null ? msg.getFechaSolicitud() : now);
		entity.setFechaActualizacion(now);
		return entity;
	}

	public long getMensajesProcesados() {
		return mensajesProcesados.get();
	}

	public long getMensajesEnviadosADlq() {
		return mensajesEnviadosADlq.get();
	}

	public String getUltimoTicketProcesado() {
		return ultimoTicketProcesado;
	}

	public String getUltimoError() {
		return ultimoError;
	}
}
