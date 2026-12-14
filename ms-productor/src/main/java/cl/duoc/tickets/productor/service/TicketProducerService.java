package cl.duoc.tickets.productor.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import cl.duoc.tickets.productor.dto.DescargaTicketResult;
import cl.duoc.tickets.productor.dto.EstadisticasReporteResponse;
import cl.duoc.tickets.productor.dto.EventoEstadistica;
import cl.duoc.tickets.productor.dto.GenerarTicketRequest;
import cl.duoc.tickets.productor.dto.ModificarTicketRequest;
import cl.duoc.tickets.productor.dto.TicketGeneracionMessage;
import cl.duoc.tickets.productor.exception.TicketNotFoundException;
import cl.duoc.tickets.productor.model.TicketEntity;
import cl.duoc.tickets.productor.repository.TicketRepository;

@Service
public class TicketProducerService {

	private static final Logger log = LoggerFactory.getLogger(TicketProducerService.class);
	private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
	private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

	private final RabbitTemplate rabbitTemplate;
	private final TicketRepository ticketRepository;
	private final S3StorageService s3StorageService;
	private final TicketPdfGenerator pdfGenerator;

	private final String mainExchange;
	private final String mainQueue;
	private final String mainRoutingKey;

	public TicketProducerService(
			RabbitTemplate rabbitTemplate,
			TicketRepository ticketRepository,
			S3StorageService s3StorageService,
			TicketPdfGenerator pdfGenerator,
			@Value("${app.rabbitmq.exchange:tickets.exchange}") String mainExchange,
			@Value("${app.rabbitmq.queue.main:tickets.generar.queue}") String mainQueue,
			@Value("${app.rabbitmq.routing-key.main:tickets.generar}") String mainRoutingKey) {
		this.rabbitTemplate = rabbitTemplate;
		this.ticketRepository = ticketRepository;
		this.s3StorageService = s3StorageService;
		this.pdfGenerator = pdfGenerator;
		this.mainExchange = mainExchange;
		this.mainQueue = mainQueue;
		this.mainRoutingKey = mainRoutingKey;
	}

	/**
	 * 1) Productor RabbitMQ: encola la solicitud de generacion de ticket en la cola principal.
	 *    El MS Consumidor tomara este mensaje para generar el PDF, subirlo a S3 y guardarlo en PostgreSQL.
	 */
	public TicketGeneracionMessage encolarGeneracionTicket(GenerarTicketRequest request) {
		String now = nowTimestamp();
		String ticketId = "TKT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
		String codigoValidacion = "VAL-" + UUID.randomUUID().toString().replace("-", "")
				.substring(0, 12).toUpperCase(Locale.ROOT);

		String evento = request.getEvento().trim();
		String usuario = request.getUsuario().trim();
		String eventoSlug = TicketPdfGenerator.slugify(evento);
		String usuarioSlug = TicketPdfGenerator.slugify(usuario);

		String correo = (request.getCorreoUsuario() != null && !request.getCorreoUsuario().isBlank())
				? request.getCorreoUsuario().trim()
				: usuarioSlug + "@eventticket.cl";
		String categoria = (request.getCategoria() != null && !request.getCategoria().isBlank())
				? request.getCategoria().trim().toUpperCase(Locale.ROOT)
				: "GENERAL";
		String asiento = (request.getAsiento() != null && !request.getAsiento().isBlank())
				? request.getAsiento().trim().toUpperCase(Locale.ROOT)
				: "SIN-ASIGNAR";
		int cantidad = request.getCantidad() != null ? request.getCantidad() : 1;
		BigDecimal precioUnitario = request.getPrecioUnitario().setScale(2, RoundingMode.HALF_UP);
		BigDecimal precioTotal = precioUnitario.multiply(BigDecimal.valueOf(cantidad)).setScale(2, RoundingMode.HALF_UP);

		TicketGeneracionMessage msg = new TicketGeneracionMessage();
		msg.setTicketId(ticketId);
		msg.setCodigoValidacion(codigoValidacion);
		msg.setEvento(evento);
		msg.setEventoSlug(eventoSlug);
		msg.setUsuario(usuario);
		msg.setUsuarioSlug(usuarioSlug);
		msg.setCorreoUsuario(correo);
		msg.setLugar(request.getLugar().trim());
		msg.setFechaEvento(request.getFechaEvento().trim());
		msg.setCategoria(categoria);
		msg.setAsiento(asiento);
		msg.setCantidad(cantidad);
		msg.setPrecioUnitario(precioUnitario);
		msg.setPrecioTotal(precioTotal);
		msg.setFechaSolicitud(now);
		msg.setSimularError(request.isSimularError());
		msg.setTipoErrorSimulado(request.getTipoErrorSimulado());

		rabbitTemplate.convertAndSend(mainExchange, mainRoutingKey, msg);
		log.info("Mensaje enviado a RabbitMQ [exchange={}, routingKey={}, cola={}, ticketId={}, simularError={}]",
				mainExchange, mainRoutingKey, mainQueue, ticketId, msg.isSimularError());

		return msg;
	}

	public String getMainExchange() {
		return mainExchange;
	}

	public String getMainQueue() {
		return mainQueue;
	}

	public String getMainRoutingKey() {
		return mainRoutingKey;
	}

	public List<TicketEntity> listarTodos() {
		List<TicketEntity> tickets = new ArrayList<>(ticketRepository.findAll());
		tickets.sort(Comparator.comparing(TicketEntity::getFechaCreacion, Comparator.nullsLast(Comparator.reverseOrder())));
		return tickets;
	}

	public TicketEntity obtenerPorId(String ticketId) {
		return ticketRepository.findById(ticketId)
				.orElseThrow(() -> new TicketNotFoundException(
						"No se encontro el ticket '" + ticketId + "' en la base de datos (puede estar en proceso o en la DLQ si fallo)."));
	}

	/**
	 * 2) Sincroniza o re-sube un ticket existente de BD hacia AWS S3.
	 */
	public TicketEntity subirTicketAS3(String ticketId) {
		TicketEntity ticket = obtenerPorId(ticketId);
		ticket.setEnS3(true);
		ticket.setS3Bucket(s3StorageService.getBucketName());
		ticket.setS3KeyPdf(buildPdfKey(ticket.getEventoSlug(), ticket.getUsuarioSlug(), ticket.getId()));
		ticket.setS3KeyMetadata(buildMetadataKey(ticket.getId()));
		ticket.setFechaActualizacion(nowTimestamp());

		byte[] pdfBytes = pdfGenerator.generarPdf(ticket);
		ticket.setTamanoPdfBytes((long) pdfBytes.length);

		s3StorageService.subirTicket(ticket, pdfBytes);
		return ticketRepository.save(ticket);
	}

	/**
	 * 3) Descargar tickets por usuario o evento desde S3 usando registros consultados en PostgreSQL.
	 */
	public DescargaTicketResult descargarTickets(String usuario, String evento, String formato) {
		boolean tieneUsuario = usuario != null && !usuario.isBlank();
		boolean tieneEvento = evento != null && !evento.isBlank();

		if (!tieneUsuario && !tieneEvento) {
			throw new IllegalArgumentException("Debes indicar al menos el parametro 'usuario' o 'evento' para descargar tickets.");
		}

		List<TicketEntity> todos = ticketRepository.findAll();
		List<TicketEntity> coincidentes = new ArrayList<>();

		for (TicketEntity t : todos) {
			boolean matchUsuario = !tieneUsuario || coincideTexto(t.getUsuario(), t.getUsuarioSlug(), t.getCorreoUsuario(), usuario);
			boolean matchEvento = !tieneEvento || coincideTexto(t.getEvento(), t.getEventoSlug(), null, evento);
			if (matchUsuario && matchEvento) {
				coincidentes.add(t);
			}
		}

		coincidentes.sort(Comparator.comparing(TicketEntity::getFechaCreacion, Comparator.nullsLast(Comparator.naturalOrder())));

		if (coincidentes.isEmpty()) {
			throw new TicketNotFoundException(
					"No se encontraron tickets en la BD para los filtros indicados (usuario=" + usuario + ", evento=" + evento + ").");
		}

		if ("json".equalsIgnoreCase(formato)) {
			return new DescargaTicketResult(null, "application/json", "tickets.json", coincidentes);
		}

		if (coincidentes.size() == 1 && !"zip".equalsIgnoreCase(formato)) {
			TicketEntity unico = coincidentes.get(0);
			byte[] pdfBytes = s3StorageService.descargarPdf(unico.getS3KeyPdf());
			return new DescargaTicketResult(pdfBytes, "application/pdf", unico.getId() + ".pdf", coincidentes);
		}

		byte[] zipBytes = empaquetarEnZip(coincidentes);
		String sufijo = TicketPdfGenerator.slugify(tieneEvento ? evento : usuario);
		return new DescargaTicketResult(zipBytes, "application/zip", "tickets-" + sufijo + ".zip", coincidentes);
	}

	/**
	 * 4) Modificar detalles del ticket en PostgreSQL, regenerar PDF y actualizar AWS S3.
	 */
	public TicketEntity modificarTicket(String ticketId, ModificarTicketRequest request) {
		TicketEntity ticket = obtenerPorId(ticketId);
		String oldPdfKey = ticket.getS3KeyPdf();

		if (request.getEvento() != null && !request.getEvento().isBlank()) {
			ticket.setEvento(request.getEvento().trim());
			ticket.setEventoSlug(TicketPdfGenerator.slugify(ticket.getEvento()));
		}
		if (request.getUsuario() != null && !request.getUsuario().isBlank()) {
			ticket.setUsuario(request.getUsuario().trim());
			ticket.setUsuarioSlug(TicketPdfGenerator.slugify(ticket.getUsuario()));
		}
		if (request.getCorreoUsuario() != null && !request.getCorreoUsuario().isBlank()) {
			ticket.setCorreoUsuario(request.getCorreoUsuario().trim());
		}
		if (request.getLugar() != null && !request.getLugar().isBlank()) {
			ticket.setLugar(request.getLugar().trim());
		}
		if (request.getFechaEvento() != null && !request.getFechaEvento().isBlank()) {
			ticket.setFechaEvento(request.getFechaEvento().trim());
		}
		if (request.getCategoria() != null && !request.getCategoria().isBlank()) {
			ticket.setCategoria(request.getCategoria().trim().toUpperCase(Locale.ROOT));
		}
		if (request.getAsiento() != null && !request.getAsiento().isBlank()) {
			ticket.setAsiento(request.getAsiento().trim().toUpperCase(Locale.ROOT));
		}
		if (request.getCantidad() != null) {
			ticket.setCantidad(request.getCantidad());
		}
		if (request.getPrecioUnitario() != null) {
			ticket.setPrecioUnitario(request.getPrecioUnitario().setScale(2, RoundingMode.HALF_UP));
		}

		BigDecimal nuevoTotal = ticket.getPrecioUnitario()
				.multiply(BigDecimal.valueOf(ticket.getCantidad()))
				.setScale(2, RoundingMode.HALF_UP);
		ticket.setPrecioTotal(nuevoTotal);

		if (request.getEstado() != null && !request.getEstado().isBlank()) {
			ticket.setEstado(request.getEstado().trim().toUpperCase(Locale.ROOT));
		} else {
			ticket.setEstado("MODIFICADO");
		}

		String newPdfKey = buildPdfKey(ticket.getEventoSlug(), ticket.getUsuarioSlug(), ticket.getId());
		ticket.setS3KeyPdf(newPdfKey);
		ticket.setS3KeyMetadata(buildMetadataKey(ticket.getId()));
		ticket.setS3Bucket(s3StorageService.getBucketName());
		ticket.setFechaActualizacion(nowTimestamp());

		byte[] updatedPdf = pdfGenerator.generarPdf(ticket);
		ticket.setTamanoPdfBytes((long) updatedPdf.length);
		ticket.setEnS3(true);

		s3StorageService.subirTicket(ticket, updatedPdf);
		if (oldPdfKey != null && !oldPdfKey.equals(newPdfKey)) {
			s3StorageService.eliminarObjeto(oldPdfKey);
		}

		return ticketRepository.save(ticket);
	}

	/**
	 * 5) Eliminar ticket especifico de PostgreSQL y de AWS S3.
	 */
	public TicketEntity eliminarTicket(String ticketId) {
		TicketEntity ticket = obtenerPorId(ticketId);
		s3StorageService.eliminarTicket(ticket);
		ticketRepository.deleteById(ticketId);
		return ticket;
	}

	/**
	 * 6) Reportar estadisticas de ventas y reservas por evento desde PostgreSQL.
	 */
	public EstadisticasReporteResponse obtenerEstadisticas(String eventoFiltro) {
		List<TicketEntity> tickets = ticketRepository.findAll();

		if (eventoFiltro != null && !eventoFiltro.isBlank()) {
			tickets = tickets.stream()
					.filter(t -> coincideTexto(t.getEvento(), t.getEventoSlug(), null, eventoFiltro))
					.toList();
		}

		Map<String, List<TicketEntity>> porEvento = new LinkedHashMap<>();
		for (TicketEntity t : tickets) {
			String key = t.getEvento() != null ? t.getEvento() : "Sin Evento";
			porEvento.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
		}

		List<EventoEstadistica> estadisticasPorEvento = new ArrayList<>();
		long totalReservasGlobal = 0;
		long totalEntradasGlobal = 0;
		BigDecimal ingresosGlobales = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		for (Map.Entry<String, List<TicketEntity>> entry : porEvento.entrySet()) {
			String nombreEvento = entry.getKey();
			List<TicketEntity> lista = entry.getValue();

			long reservasActivas = 0;
			long entradasEvento = 0;
			BigDecimal ingresosEvento = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
			Map<String, Long> porCategoria = new LinkedHashMap<>();
			Map<String, BigDecimal> ingresosPorCategoria = new LinkedHashMap<>();
			Map<String, Long> porEstado = new LinkedHashMap<>();

			for (TicketEntity t : lista) {
				String estado = t.getEstado() != null ? t.getEstado() : "DESCONOCIDO";
				porEstado.merge(estado, 1L, Long::sum);

				if (!"CANCELADO".equalsIgnoreCase(estado)) {
					reservasActivas++;
					entradasEvento += t.getCantidad();
					BigDecimal monto = t.getPrecioTotal() != null ? t.getPrecioTotal() : BigDecimal.ZERO;
					ingresosEvento = ingresosEvento.add(monto);

					String cat = t.getCategoria() != null ? t.getCategoria() : "GENERAL";
					porCategoria.merge(cat, 1L, Long::sum);
					ingresosPorCategoria.merge(cat, monto, BigDecimal::add);
				}
			}

			BigDecimal promedio = reservasActivas > 0
					? ingresosEvento.divide(BigDecimal.valueOf(reservasActivas), 2, RoundingMode.HALF_UP)
					: BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

			EventoEstadistica est = new EventoEstadistica();
			est.setEvento(nombreEvento);
			est.setTotalReservas(lista.size());
			est.setTotalEntradas(entradasEvento);
			est.setIngresosTotales(ingresosEvento.setScale(2, RoundingMode.HALF_UP));
			est.setPrecioPromedioPorReserva(promedio);
			est.setReservasPorCategoria(porCategoria);
			est.setIngresosPorCategoria(ingresosPorCategoria);
			est.setReservasPorEstado(porEstado);

			estadisticasPorEvento.add(est);

			totalReservasGlobal += lista.size();
			totalEntradasGlobal += entradasEvento;
			ingresosGlobales = ingresosGlobales.add(ingresosEvento);
		}

		EstadisticasReporteResponse reporte = new EstadisticasReporteResponse();
		reporte.setFechaReporte(nowTimestamp());
		reporte.setFuenteDatos("PostgreSQL + AWS S3");
		reporte.setBucketS3(s3StorageService.getBucketName());
		reporte.setTotalEventos(estadisticasPorEvento.size());
		reporte.setTotalReservas(totalReservasGlobal);
		reporte.setTotalEntradas(totalEntradasGlobal);
		reporte.setIngresosTotales(ingresosGlobales.setScale(2, RoundingMode.HALF_UP));
		reporte.setEstadisticasPorEvento(estadisticasPorEvento);

		return reporte;
	}

	private byte[] empaquetarEnZip(List<TicketEntity> tickets) {
		try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
				ZipOutputStream zos = new ZipOutputStream(baos)) {
			for (TicketEntity t : tickets) {
				byte[] pdfBytes = s3StorageService.descargarPdf(t.getS3KeyPdf());
				String entryName = t.getEventoSlug() + "_" + t.getUsuarioSlug() + "_" + t.getId() + ".pdf";
				zos.putNextEntry(new ZipEntry(entryName));
				zos.write(pdfBytes);
				zos.closeEntry();
			}
			zos.finish();
			return baos.toByteArray();
		} catch (IOException ex) {
			throw new IllegalStateException("Error al comprimir tickets en archivo ZIP", ex);
		}
	}

	private boolean coincideTexto(String valorOriginal, String valorSlug, String valorSecundario, String filtro) {
		String filtroLower = filtro.trim().toLowerCase(Locale.ROOT);
		String filtroSlug = TicketPdfGenerator.slugify(filtro);

		if (valorOriginal != null && valorOriginal.toLowerCase(Locale.ROOT).contains(filtroLower)) {
			return true;
		}
		if (valorSlug != null && !filtroSlug.equals("sin-dato") && valorSlug.contains(filtroSlug)) {
			return true;
		}
		return valorSecundario != null && valorSecundario.toLowerCase(Locale.ROOT).contains(filtroLower);
	}

	private String buildPdfKey(String eventoSlug, String usuarioSlug, String ticketId) {
		return "tickets/" + eventoSlug + "/" + usuarioSlug + "/" + ticketId + ".pdf";
	}

	private String buildMetadataKey(String ticketId) {
		return "metadata/" + ticketId + ".json";
	}

	private String nowTimestamp() {
		return OffsetDateTime.now(ZONA_CHILE).format(ISO_FORMATTER);
	}
}
