package cl.duoc.tickets.productor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import cl.duoc.tickets.productor.dto.TicketGeneracionMessage;
import cl.duoc.tickets.productor.model.TicketEntity;
import cl.duoc.tickets.productor.repository.TicketRepository;
import cl.duoc.tickets.productor.service.S3StorageService;
import cl.duoc.tickets.productor.service.TicketPdfGenerator;

@SpringBootTest
@AutoConfigureMockMvc
class ProductorApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TicketRepository ticketRepository;

	@Autowired
	private TicketPdfGenerator pdfGenerator;

	@Autowired
	private Queue ticketsMainQueue;

	@Autowired
	private Queue ticketsDlqQueue;

	@MockBean
	private RabbitTemplate rabbitTemplate;

	@MockBean
	private S3StorageService s3StorageService;

	@BeforeEach
	void setUp() {
		ticketRepository.deleteAll();
		when(s3StorageService.getBucketName()).thenReturn("bucket-test");
	}

	@Test
	void topologiaRabbitMqConfiguraColaPrincipalConDlq() {
		assertThat(ticketsMainQueue.getName()).isEqualTo("tickets.generar.queue");
		assertThat(ticketsMainQueue.getArguments())
				.containsEntry("x-dead-letter-exchange", "tickets.dlx")
				.containsEntry("x-dead-letter-routing-key", "tickets.dlq");
		assertThat(ticketsDlqQueue.getName()).isEqualTo("tickets.dlq.queue");
	}

	@Test
	void endpointsRechazanSinJwtCon401() throws Exception {
		mockMvc.perform(post("/api/tickets/generar").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/tickets"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/tickets/estadisticas"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void generarTicketEncolaMensajeEnRabbitMqYRetorna202() throws Exception {
		String json = """
				{
				  "evento": "Concierto Rock Santiago 2026",
				  "usuario": "Juan Perez",
				  "correoUsuario": "juan@duocuc.cl",
				  "lugar": "Movistar Arena",
				  "fechaEvento": "2026-12-20 21:00",
				  "categoria": "VIP",
				  "asiento": "A-12",
				  "cantidad": 2,
				  "precioUnitario": 45000
				}
				""";

		mockMvc.perform(post("/api/tickets/generar")
				.with(jwt())
				.contentType(MediaType.APPLICATION_JSON)
				.content(json))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.estado").value("ENCOLADO"))
				.andExpect(jsonPath("$.cola").value("tickets.generar.queue"))
				.andExpect(jsonPath("$.ticketId").isNotEmpty());

		ArgumentCaptor<TicketGeneracionMessage> captor = ArgumentCaptor.forClass(TicketGeneracionMessage.class);
		verify(rabbitTemplate).convertAndSend(eq("tickets.exchange"), eq("tickets.generar"), captor.capture());

		TicketGeneracionMessage enviado = captor.getValue();
		assertThat(enviado.getEvento()).isEqualTo("Concierto Rock Santiago 2026");
		assertThat(enviado.getPrecioTotal()).isEqualByComparingTo(new BigDecimal("90000.00"));
		assertThat(enviado.isSimularError()).isFalse();

		// El productor NO debe guardar directamente en BD; eso lo hace el MS Consumidor
		assertThat(ticketRepository.count()).isZero();
	}

	@Test
	void endpointsConsultaDescargaModificacionEstadisticasYEliminacionSobreBdYS3() throws Exception {
		TicketEntity entity = new TicketEntity();
		entity.setId("TKT-TEST0001");
		entity.setCodigoValidacion("VAL-TEST123456");
		entity.setEvento("Festival Cloud Native");
		entity.setEventoSlug("festival-cloud-native");
		entity.setUsuario("Hugo Lopez");
		entity.setUsuarioSlug("hugo-lopez");
		entity.setCorreoUsuario("hugo@duocuc.cl");
		entity.setLugar("Teatro Caupolican");
		entity.setFechaEvento("2026-12-22 20:00");
		entity.setCategoria("VIP");
		entity.setAsiento("A-05");
		entity.setCantidad(2);
		entity.setPrecioUnitario(new BigDecimal("30000.00"));
		entity.setPrecioTotal(new BigDecimal("60000.00"));
		entity.setEstado("CONFIRMADO");
		entity.setEnS3(true);
		entity.setS3Bucket("bucket-test");
		entity.setS3KeyPdf("tickets/festival-cloud-native/hugo-lopez/TKT-TEST0001.pdf");
		entity.setS3KeyMetadata("metadata/TKT-TEST0001.json");
		entity.setTamanoPdfBytes(2000L);
		entity.setFechaCreacion("2026-12-14T15:00:00-03:00");
		entity.setFechaActualizacion("2026-12-14T15:00:00-03:00");
		ticketRepository.save(entity);

		byte[] pdfBytes = pdfGenerator.generarPdf(entity);
		when(s3StorageService.descargarPdf(anyString())).thenReturn(pdfBytes);

		mockMvc.perform(get("/api/tickets").with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(1));

		mockMvc.perform(get("/api/tickets/descargar").param("usuario", "Hugo").with(jwt()))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.APPLICATION_PDF));

		mockMvc.perform(put("/api/tickets/TKT-TEST0001")
				.with(jwt())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"asiento\":\"VIP-01\",\"precioUnitario\":40000}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ticket.estado").value("MODIFICADO"))
				.andExpect(jsonPath("$.ticket.precioTotal").value(80000.0));

		mockMvc.perform(get("/api/tickets/estadisticas").with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalEventos").value(1))
				.andExpect(jsonPath("$.ingresosTotales").value(80000.0));

		mockMvc.perform(delete("/api/tickets/TKT-TEST0001").with(jwt()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketId").value("TKT-TEST0001"));

		assertThat(ticketRepository.count()).isZero();
	}
}
