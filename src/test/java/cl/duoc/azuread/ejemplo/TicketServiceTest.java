package cl.duoc.azuread.ejemplo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.azuread.ejemplo.dto.DescargaTicketResult;
import cl.duoc.azuread.ejemplo.dto.EstadisticasReporteResponse;
import cl.duoc.azuread.ejemplo.dto.GenerarTicketRequest;
import cl.duoc.azuread.ejemplo.dto.ModificarTicketRequest;
import cl.duoc.azuread.ejemplo.model.Ticket;
import cl.duoc.azuread.ejemplo.service.S3StorageService;
import cl.duoc.azuread.ejemplo.service.TicketPdfGenerator;
import cl.duoc.azuread.ejemplo.service.TicketService;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

	@Mock
	private S3StorageService s3StorageService;

	@TempDir
	Path tempDir;

	private TicketPdfGenerator pdfGenerator;
	private TicketService ticketService;

	@BeforeEach
	void setUp() {
		pdfGenerator = new TicketPdfGenerator();
		when(s3StorageService.getBucketName()).thenReturn("bucket-test-tickets");
		ticketService = new TicketService(pdfGenerator, s3StorageService, new ObjectMapper(), tempDir.toString());
	}

	@Test
	void generarYSubirTicketAS3GeneraPdfValido() {
		GenerarTicketRequest req = crearRequest("Concierto Rock Santiago", "Juan Pérez", "VIP", 2, "45000");

		Ticket generado = ticketService.generarTicket(req);
		assertThat(generado.getId()).startsWith("TKT-");
		assertThat(generado.getEstado()).isEqualTo("GENERADO");
		assertThat(generado.isEnS3()).isFalse();
		assertThat(generado.getPrecioTotal()).isEqualByComparingTo(new BigDecimal("90000.00"));
		assertThat(generado.getTamanoPdfBytes()).isGreaterThan(500);
		assertThat(generado.getEventoSlug()).isEqualTo("concierto-rock-santiago");
		assertThat(generado.getUsuarioSlug()).isEqualTo("juan-perez");

		Ticket subido = ticketService.subirTicketAS3(generado.getId());
		assertThat(subido.isEnS3()).isTrue();
		assertThat(subido.getEstado()).isEqualTo("CONFIRMADO");

		ArgumentCaptor<byte[]> pdfCaptor = ArgumentCaptor.forClass(byte[].class);
		verify(s3StorageService).subirTicket(eq(subido), pdfCaptor.capture());

		String pdfHeader = new String(pdfCaptor.getValue(), 0, 5, StandardCharsets.US_ASCII);
		assertThat(pdfHeader).isEqualTo("%PDF-");
	}

	@Test
	void descargarUnTicketRetornaPdfYMultiplesRetornaZip() throws Exception {
		Ticket t1 = ticketService.generarTicket(crearRequest("Lollapalooza Chile", "Ana Gomez", "VIP", 1, "80000"));
		Ticket t2 = ticketService.generarTicket(crearRequest("Lollapalooza Chile", "Carlos Soto", "GENERAL", 2, "40000"));
		byte[] pdf1 = pdfGenerator.generarPdf(t1);
		byte[] pdf2 = pdfGenerator.generarPdf(t2);

		when(s3StorageService.listarTodosLosTickets()).thenReturn(List.of(t1, t2));
		when(s3StorageService.descargarPdf(t1.getS3KeyPdf())).thenReturn(pdf1);
		when(s3StorageService.descargarPdf(t2.getS3KeyPdf())).thenReturn(pdf2);

		// 1 coincidencia por usuario -> PDF
		DescargaTicketResult resPdf = ticketService.descargarTickets("Ana", null, null);
		assertThat(resPdf.getContentType()).isEqualTo("application/pdf");
		assertThat(resPdf.getFilename()).isEqualTo(t1.getId() + ".pdf");
		assertThat(new String(resPdf.getContent(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

		// 2 coincidencias por evento -> ZIP con ambos PDFs
		DescargaTicketResult resZip = ticketService.descargarTickets(null, "Lollapalooza", null);
		assertThat(resZip.getContentType()).isEqualTo("application/zip");
		List<String> zipNames = new ArrayList<>();
		try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(resZip.getContent()))) {
			ZipEntry entry;
			while ((entry = zis.getNextEntry()) != null) {
				zipNames.add(entry.getName());
			}
		}
		assertThat(zipNames).hasSize(2);

		// Sin filtros -> IllegalArgumentException
		assertThatThrownBy(() -> ticketService.descargarTickets(null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void modificarTicketEnS3RegeneraPdfYEliminaKeyAnteriorSiCambiaEvento() {
		Ticket original = ticketService.generarTicket(crearRequest("Evento Antiguo", "Maria Lopez", "GENERAL", 1, "20000"));
		original.setEnS3(true);
		String oldKey = original.getS3KeyPdf();

		when(s3StorageService.obtenerTicketMetadata(original.getId())).thenReturn(Optional.of(original));

		ModificarTicketRequest modReq = new ModificarTicketRequest();
		modReq.setEvento("Evento Renovado");
		modReq.setCategoria("VIP");
		modReq.setAsiento("A-01");
		modReq.setCantidad(3);
		modReq.setPrecioUnitario(new BigDecimal("35000"));

		Ticket modificado = ticketService.modificarTicket(original.getId(), modReq);
		assertThat(modificado.getEstado()).isEqualTo("MODIFICADO");
		assertThat(modificado.getPrecioTotal()).isEqualByComparingTo(new BigDecimal("105000.00"));
		assertThat(modificado.getS3KeyPdf()).contains("evento-renovado");

		verify(s3StorageService).subirTicket(eq(modificado), any(byte[].class));
		verify(s3StorageService).eliminarObjeto(oldKey);
	}

	@Test
	void eliminarTicketBorraDeS3() {
		Ticket ticket = ticketService.generarTicket(crearRequest("Festival Jazz", "Pedro Silva", "PLATEA", 1, "25000"));
		ticket.setEnS3(true);
		when(s3StorageService.obtenerTicketMetadata(ticket.getId())).thenReturn(Optional.of(ticket));

		Ticket eliminado = ticketService.eliminarTicket(ticket.getId());
		assertThat(eliminado.getId()).isEqualTo(ticket.getId());
		verify(s3StorageService).eliminarTicket(ticket);
	}

	@Test
	void estadisticasAgrupanCorrectamentePorEventoYExcluyenCanceladosDeIngresos() {
		Ticket t1 = ticketService.generarTicket(crearRequest("Concierto Rock", "User 1", "VIP", 2, "50000"));
		t1.setEstado("CONFIRMADO");
		Ticket t2 = ticketService.generarTicket(crearRequest("Concierto Rock", "User 2", "GENERAL", 1, "20000"));
		t2.setEstado("CANCELADO");
		Ticket t3 = ticketService.generarTicket(crearRequest("Feria Tech", "User 3", "GENERAL", 3, "15000"));
		t3.setEstado("CONFIRMADO");

		when(s3StorageService.listarTodosLosTickets()).thenReturn(List.of(t1, t2, t3));

		EstadisticasReporteResponse reporte = ticketService.obtenerEstadisticas(null);
		assertThat(reporte.getTotalEventos()).isEqualTo(2);
		assertThat(reporte.getTotalReservas()).isEqualTo(3);
		assertThat(reporte.getTotalEntradas()).isEqualTo(5); // 2 + 3 (excluye cancelado)
		assertThat(reporte.getIngresosTotales()).isEqualByComparingTo(new BigDecimal("145000.00"));
		assertThat(reporte.getEstadisticasPorEvento()).hasSize(2);
	}

	private GenerarTicketRequest crearRequest(String evento, String usuario, String categoria, int cantidad,
			String precio) {
		GenerarTicketRequest req = new GenerarTicketRequest();
		req.setEvento(evento);
		req.setUsuario(usuario);
		req.setLugar("Movistar Arena, Santiago");
		req.setFechaEvento("2026-12-20 21:00");
		req.setCategoria(categoria);
		req.setAsiento("B-10");
		req.setCantidad(cantidad);
		req.setPrecioUnitario(new BigDecimal(precio));
		return req;
	}
}
