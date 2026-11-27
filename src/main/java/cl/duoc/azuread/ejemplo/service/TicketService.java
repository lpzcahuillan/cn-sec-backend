package cl.duoc.azuread.ejemplo.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.azuread.ejemplo.dto.DescargaTicketResult;
import cl.duoc.azuread.ejemplo.dto.EstadisticasReporteResponse;
import cl.duoc.azuread.ejemplo.dto.EventoEstadistica;
import cl.duoc.azuread.ejemplo.dto.GenerarTicketRequest;
import cl.duoc.azuread.ejemplo.dto.ModificarTicketRequest;
import cl.duoc.azuread.ejemplo.exception.TicketNotFoundException;
import cl.duoc.azuread.ejemplo.model.Ticket;

@Service
public class TicketService {

	private static final Logger log = LoggerFactory.getLogger(TicketService.class);
	private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
	private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

	private final TicketPdfGenerator pdfGenerator;
	private final S3StorageService s3StorageService;
	private final ObjectMapper objectMapper;
	private final Path stagingDir;

	private final Map<String, Ticket> stagingTickets = new ConcurrentHashMap<>();

	public TicketService(TicketPdfGenerator pdfGenerator, S3StorageService s3StorageService, ObjectMapper objectMapper,
			@Value("${app.tickets.staging-dir:/tmp/tickets-staging}") String stagingDirPath) {
		this.pdfGenerator = pdfGenerator;
		this.s3StorageService = s3StorageService;
		this.objectMapper = objectMapper;
		this.stagingDir = Paths.get(stagingDirPath);
		initStagingDir();
	}

	private void initStagingDir() {
		try {
			Files.createDirectories(stagingDir);
		} catch (IOException ex) {
			log.warn("No se pudo inicializar el directorio de staging {}: {}", stagingDir, ex.getMessage());
		}
	}

	/**
	 * 1) Generar ticket: crea el ticket y genera su archivo PDF real en staging local.
	 */
	public Ticket generarTicket(GenerarTicketRequest request) {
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

		Ticket ticket = new Ticket();
		ticket.setId(ticketId);
		ticket.setCodigoValidacion(codigoValidacion);
		ticket.setEvento(evento);
		ticket.setEventoSlug(eventoSlug);
		ticket.setUsuario(usuario);
		ticket.setUsuarioSlug(usuarioSlug);
		ticket.setCorreoUsuario(correo);
		ticket.setLugar(request.getLugar().trim());
		ticket.setFechaEvento(request.getFechaEvento().trim());
		ticket.setCategoria(categoria);
		ticket.setAsiento(asiento);
		ticket.setCantidad(cantidad);
		ticket.setPrecioUnitario(precioUnitario);
		ticket.setPrecioTotal(precioTotal);
		ticket.setEstado("GENERADO");
		ticket.setEnS3(false);
		ticket.setS3Bucket(s3StorageService.getBucketName());
		ticket.setS3KeyPdf(buildPdfKey(eventoSlug, usuarioSlug, ticketId));
		ticket.setS3KeyMetadata(buildMetadataKey(ticketId));
		ticket.setFechaCreacion(now);
		ticket.setFechaActualizacion(now);

		byte[] pdfBytes = pdfGenerator.generarPdf(ticket);
		ticket.setTamanoPdfBytes(pdfBytes.length);

		guardarEnStaging(ticket, pdfBytes);
		log.info("Ticket generado localmente: {} ({} bytes)", ticketId, pdfBytes.length);

		if (request.isSubirAS3()) {
			return subirTicketAS3(ticketId);
		}
		return ticket;
	}

	/**
	 * 2) Subir ticket a S3: toma un ticket generado y sube el PDF y su metadata al bucket S3.
	 */
	public Ticket subirTicketAS3(String ticketId) {
		Ticket ticket = buscarEnStaging(ticketId)
				.or(() -> s3StorageService.obtenerTicketMetadata(ticketId))
				.orElseThrow(() -> new TicketNotFoundException(
						"No se encontro el ticket con ID '" + ticketId + "' para subir a S3. Primero generalo con POST /api/tickets/generar."));

		if ("GENERADO".equalsIgnoreCase(ticket.getEstado())) {
			ticket.setEstado("CONFIRMADO");
		}
		ticket.setEnS3(true);
		ticket.setS3Bucket(s3StorageService.getBucketName());
		ticket.setS3KeyPdf(buildPdfKey(ticket.getEventoSlug(), ticket.getUsuarioSlug(), ticket.getId()));
		ticket.setS3KeyMetadata(buildMetadataKey(ticket.getId()));
		ticket.setFechaActualizacion(nowTimestamp());

		byte[] pdfBytes = pdfGenerator.generarPdf(ticket);
		ticket.setTamanoPdfBytes(pdfBytes.length);

		s3StorageService.subirTicket(ticket, pdfBytes);
		eliminarDeStaging(ticketId);

		return ticket;
	}

	/**
	 * 3) Descargar tickets por usuario o evento desde S3 (PDF individual, ZIP si hay multiples, o JSON).
	 */
	public DescargaTicketResult descargarTickets(String usuario, String evento, String formato) {
		boolean tieneUsuario = usuario != null && !usuario.isBlank();
		boolean tieneEvento = evento != null && !evento.isBlank();

		if (!tieneUsuario && !tieneEvento) {
			throw new IllegalArgumentException("Debes indicar al menos el parametro 'usuario' o 'evento' para descargar tickets.");
		}

		List<Ticket> todos = s3StorageService.listarTodosLosTickets();
		List<Ticket> coincidentes = new ArrayList<>();

		for (Ticket t : todos) {
			boolean matchUsuario = !tieneUsuario || coincideTexto(t.getUsuario(), t.getUsuarioSlug(), t.getCorreoUsuario(), usuario);
			boolean matchEvento = !tieneEvento || coincideTexto(t.getEvento(), t.getEventoSlug(), null, evento);
			if (matchUsuario && matchEvento) {
				coincidentes.add(t);
			}
		}

		coincidentes.sort(Comparator.comparing(Ticket::getFechaCreacion, Comparator.nullsLast(Comparator.naturalOrder())));

		if (coincidentes.isEmpty()) {
			throw new TicketNotFoundException(
					"No se encontraron tickets en S3 para los filtros indicados (usuario=" + usuario + ", evento=" + evento + ").");
		}

		if ("json".equalsIgnoreCase(formato)) {
			return new DescargaTicketResult(null, "application/json", "tickets.json", coincidentes);
		}

		if (coincidentes.size() == 1 && !"zip".equalsIgnoreCase(formato)) {
			Ticket unico = coincidentes.get(0);
			byte[] pdfBytes = s3StorageService.descargarPdf(unico.getS3KeyPdf());
			return new DescargaTicketResult(pdfBytes, "application/pdf", unico.getId() + ".pdf", coincidentes);
		}

		// Varios tickets (o formato=zip): empaquetar los PDFs reales descargados desde S3 en un ZIP
		byte[] zipBytes = empaquetarEnZip(coincidentes);
		String sufijo = TicketPdfGenerator.slugify(tieneEvento ? evento : usuario);
		return new DescargaTicketResult(zipBytes, "application/zip", "tickets-" + sufijo + ".zip", coincidentes);
	}

	/**
	 * 4) Modificar detalles de un ticket existente, regenerando el PDF y actualizando S3.
	 */
	public Ticket modificarTicket(String ticketId, ModificarTicketRequest request) {
		Optional<Ticket> fromS3 = s3StorageService.obtenerTicketMetadata(ticketId);
		Ticket ticket = fromS3.or(() -> buscarEnStaging(ticketId))
				.orElseThrow(() -> new TicketNotFoundException("No se encontro el ticket con ID '" + ticketId + "'."));

		boolean estabaEnS3 = fromS3.isPresent() || ticket.isEnS3();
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
		ticket.setTamanoPdfBytes(updatedPdf.length);

		if (estabaEnS3) {
			ticket.setEnS3(true);
			s3StorageService.subirTicket(ticket, updatedPdf);
			if (oldPdfKey != null && !oldPdfKey.equals(newPdfKey)) {
				s3StorageService.eliminarObjeto(oldPdfKey);
			}
			eliminarDeStaging(ticketId);
		} else {
			guardarEnStaging(ticket, updatedPdf);
		}

		return ticket;
	}

	/**
	 * 5) Eliminar un ticket especifico (borra PDF y metadata de S3 y limpia staging).
	 */
	public Ticket eliminarTicket(String ticketId) {
		Optional<Ticket> fromS3 = s3StorageService.obtenerTicketMetadata(ticketId);
		Optional<Ticket> fromStaging = buscarEnStaging(ticketId);

		if (fromS3.isEmpty() && fromStaging.isEmpty()) {
			throw new TicketNotFoundException("No se encontro el ticket con ID '" + ticketId + "' para eliminar.");
		}

		Ticket ticket = fromS3.orElseGet(fromStaging::get);
		if (fromS3.isPresent()) {
			s3StorageService.eliminarTicket(ticket);
		}
		eliminarDeStaging(ticketId);

		return ticket;
	}

	/**
	 * 6) Reportar estadisticas de ventas y reservas por evento (leidas en tiempo real desde S3).
	 */
	public EstadisticasReporteResponse obtenerEstadisticas(String eventoFiltro) {
		List<Ticket> tickets = s3StorageService.listarTodosLosTickets();

		if (eventoFiltro != null && !eventoFiltro.isBlank()) {
			tickets = tickets.stream()
					.filter(t -> coincideTexto(t.getEvento(), t.getEventoSlug(), null, eventoFiltro))
					.toList();
		}

		Map<String, List<Ticket>> porEvento = new LinkedHashMap<>();
		for (Ticket t : tickets) {
			String key = t.getEvento() != null ? t.getEvento() : "Sin Evento";
			porEvento.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
		}

		List<EventoEstadistica> estadisticasPorEvento = new ArrayList<>();
		long totalReservasGlobal = 0;
		long totalEntradasGlobal = 0;
		BigDecimal ingresosGlobales = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

		for (Map.Entry<String, List<Ticket>> entry : porEvento.entrySet()) {
			String nombreEvento = entry.getKey();
			List<Ticket> lista = entry.getValue();

			long reservasActivas = 0;
			long entradasEvento = 0;
			BigDecimal ingresosEvento = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
			Map<String, Long> porCategoria = new LinkedHashMap<>();
			Map<String, BigDecimal> ingresosPorCategoria = new LinkedHashMap<>();
			Map<String, Long> porEstado = new LinkedHashMap<>();

			for (Ticket t : lista) {
				String estado = t.getEstado() != null ? t.getEstado() : "DESCONOCIDO";
				porEstado.merge(estado, 1L, Long::sum);

				boolean cancelado = "CANCELADO".equalsIgnoreCase(estado);
				if (!cancelado) {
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
		reporte.setBucketS3(s3StorageService.getBucketName());
		reporte.setTotalEventos(estadisticasPorEvento.size());
		reporte.setTotalReservas(totalReservasGlobal);
		reporte.setTotalEntradas(totalEntradasGlobal);
		reporte.setIngresosTotales(ingresosGlobales.setScale(2, RoundingMode.HALF_UP));
		reporte.setEstadisticasPorEvento(estadisticasPorEvento);

		return reporte;
	}

	private byte[] empaquetarEnZip(List<Ticket> tickets) {
		try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
				ZipOutputStream zos = new ZipOutputStream(baos)) {
			for (Ticket t : tickets) {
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

	private void guardarEnStaging(Ticket ticket, byte[] pdfBytes) {
		stagingTickets.put(ticket.getId(), ticket);
		try {
			Files.createDirectories(stagingDir);
			Files.write(stagingDir.resolve(ticket.getId() + ".pdf"), pdfBytes);
			objectMapper.writerWithDefaultPrettyPrinter()
					.writeValue(stagingDir.resolve(ticket.getId() + ".json").toFile(), ticket);
		} catch (IOException ex) {
			log.warn("No se pudo persistir staging local para {}: {}", ticket.getId(), ex.getMessage());
		}
	}

	private Optional<Ticket> buscarEnStaging(String ticketId) {
		Ticket cached = stagingTickets.get(ticketId);
		if (cached != null) {
			return Optional.of(cached);
		}
		Path jsonPath = stagingDir.resolve(ticketId + ".json");
		if (Files.exists(jsonPath)) {
			try {
				Ticket loaded = objectMapper.readValue(jsonPath.toFile(), Ticket.class);
				stagingTickets.put(ticketId, loaded);
				return Optional.of(loaded);
			} catch (IOException ex) {
				log.warn("No se pudo leer staging local {}: {}", jsonPath, ex.getMessage());
			}
		}
		return Optional.empty();
	}

	private void eliminarDeStaging(String ticketId) {
		stagingTickets.remove(ticketId);
		try {
			Files.deleteIfExists(stagingDir.resolve(ticketId + ".pdf"));
			Files.deleteIfExists(stagingDir.resolve(ticketId + ".json"));
		} catch (IOException ex) {
			log.warn("No se pudo limpiar staging local para {}: {}", ticketId, ex.getMessage());
		}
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
