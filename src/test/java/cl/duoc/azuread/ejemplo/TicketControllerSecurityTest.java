package cl.duoc.azuread.ejemplo;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.azuread.ejemplo.model.Ticket;
import cl.duoc.azuread.ejemplo.service.S3StorageService;
import cl.duoc.azuread.ejemplo.service.TicketPdfGenerator;

@SpringBootTest
@AutoConfigureMockMvc
class TicketControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TicketPdfGenerator pdfGenerator;

	@MockBean
	private S3StorageService s3StorageService;

	@Test
	void todosLosEndpointsRechazanSinJwtCon401() throws Exception {
		mockMvc.perform(post("/api/tickets/generar")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/tickets/TKT-12345678/subir-s3"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/tickets/descargar").param("usuario", "juan"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(put("/api/tickets/TKT-12345678")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(delete("/api/tickets/TKT-12345678"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/tickets/estadisticas"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void flujoCompletoConJwtValidoFuncionaEnTodosLosEndpoints() throws Exception {
		when(s3StorageService.getBucketName()).thenReturn("tickets-eventos-test");

		// 1) Generar ticket
		String generarJson = """
				{
				  "evento": "Festival Cloud Native 2026",
				  "usuario": "Hugo Estudiante",
				  "correoUsuario": "hugo@duocuc.cl",
				  "lugar": "Teatro Caupolican",
				  "fechaEvento": "2026-12-18 20:00",
				  "categoria": "VIP",
				  "asiento": "F-05",
				  "cantidad": 2,
				  "precioUnitario": 30000
				}
				""";

		String generarResp = mockMvc.perform(post("/api/tickets/generar")
				.with(jwt())
				.contentType(MediaType.APPLICATION_JSON)
				.content(generarJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ticket.id").isNotEmpty())
				.andExpect(jsonPath("$.ticket.estado").value("GENERADO"))
				.andReturn().getResponse().getContentAsString();

		JsonNode node = objectMapper.readTree(generarResp);
		String ticketId = node.get("ticket").get("id").asText();

		// 2) Subir ticket a S3
		String subirResp = mockMvc.perform(post("/api/tickets/" + ticketId + "/subir-s3")
				.with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ticket.enS3").value(true))
				.andExpect(jsonPath("$.ticket.estado").value("CONFIRMADO"))
				.andReturn().getResponse().getContentAsString();

		Ticket ticketEnS3 = objectMapper.treeToValue(objectMapper.readTree(subirResp).get("ticket"), Ticket.class);
		byte[] pdfBytes = pdfGenerator.generarPdf(ticketEnS3);

		when(s3StorageService.obtenerTicketMetadata(ticketId)).thenReturn(Optional.of(ticketEnS3));
		when(s3StorageService.listarTodosLosTickets()).thenReturn(List.of(ticketEnS3));
		when(s3StorageService.descargarPdf(anyString())).thenReturn(pdfBytes);

		// 3) Descargar ticket por usuario (PDF)
		mockMvc.perform(get("/api/tickets/descargar")
				.param("usuario", "Hugo")
				.with(jwt()))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.APPLICATION_PDF))
				.andExpect(header().string("X-Tickets-Count", "1"));

		// 4) Modificar ticket
		String modJson = """
				{
				  "asiento": "A-01",
				  "precioUnitario": 35000
				}
				""";
		mockMvc.perform(put("/api/tickets/" + ticketId)
				.with(jwt())
				.contentType(MediaType.APPLICATION_JSON)
				.content(modJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ticket.estado").value("MODIFICADO"))
				.andExpect(jsonPath("$.ticket.asiento").value("A-01"))
				.andExpect(jsonPath("$.ticket.precioTotal").value(70000.0));

		// 5) Estadisticas por evento
		ticketEnS3.setPrecioTotal(new BigDecimal("70000.00"));
		mockMvc.perform(get("/api/tickets/estadisticas")
				.with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalEventos").value(1))
				.andExpect(jsonPath("$.totalReservas").value(1))
				.andExpect(jsonPath("$.ingresosTotales").value(70000.0));

		// 6) Eliminar ticket
		mockMvc.perform(delete("/api/tickets/" + ticketId)
				.with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketId").value(ticketId))
				.andExpect(jsonPath("$.eliminadoDeS3").value(true));
	}
}
