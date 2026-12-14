package cl.duoc.tickets.consumidor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import cl.duoc.tickets.consumidor.dto.TicketGeneracionMessage;
import cl.duoc.tickets.consumidor.listener.TicketConsumerListener;
import cl.duoc.tickets.consumidor.model.TicketEntity;
import cl.duoc.tickets.consumidor.repository.TicketRepository;
import cl.duoc.tickets.consumidor.service.S3StorageService;

@SpringBootTest
class ConsumidorApplicationTests {

	@Autowired
	private TicketConsumerListener listener;

	@Autowired
	private TicketRepository ticketRepository;

	@Autowired
	private Queue ticketsMainQueue;

	@Autowired
	private Queue ticketsDlqQueue;

	@MockBean
	private S3StorageService s3StorageService;

	@BeforeEach
	void setUp() {
		ticketRepository.deleteAll();
		when(s3StorageService.getBucketName()).thenReturn("bucket-consumidor-test");
	}

	@Test
	void topologiaRabbitMqConfiguraColaPrincipalYDlq() {
		assertThat(ticketsMainQueue.getName()).isEqualTo("tickets.generar.queue");
		assertThat(ticketsMainQueue.getArguments())
				.containsEntry("x-dead-letter-exchange", "tickets.dlx")
				.containsEntry("x-dead-letter-routing-key", "tickets.dlq");
		assertThat(ticketsDlqQueue.getName()).isEqualTo("tickets.dlq.queue");
	}

	@Test
	void consumirMensajeValidoGeneraPdfSubeAS3YGuardaEnBaseDeDatos() {
		TicketGeneracionMessage msg = crearMensaje("TKT-OK000001", "Concierto Rock Santiago");

		listener.procesarGeneracionTicket(msg);

		ArgumentCaptor<byte[]> pdfCaptor = ArgumentCaptor.forClass(byte[].class);
		verify(s3StorageService).subirTicket(any(TicketEntity.class), pdfCaptor.capture());

		String header = new String(pdfCaptor.getValue(), 0, 5, StandardCharsets.US_ASCII);
		assertThat(header).isEqualTo("%PDF-");

		TicketEntity guardado = ticketRepository.findById("TKT-OK000001").orElseThrow();
		assertThat(guardado.getEstado()).isEqualTo("CONFIRMADO");
		assertThat(guardado.isEnS3()).isTrue();
		assertThat(guardado.getPrecioTotal()).isEqualByComparingTo(new BigDecimal("90000.00"));
	}

	@Test
	void errorSimuladoEnS3RechazaSinRequeueParaEnviarADlq() {
		TicketGeneracionMessage msg = crearMensaje("TKT-DLQ00001", "Evento Prueba DLQ S3");
		msg.setSimularError(true);
		msg.setTipoErrorSimulado("S3");

		assertThatThrownBy(() -> listener.procesarGeneracionTicket(msg))
				.isInstanceOf(AmqpRejectAndDontRequeueException.class)
				.hasMessageContaining("enviado a DLQ");

		verify(s3StorageService, never()).subirTicket(any(), any());
		assertThat(ticketRepository.findById("TKT-DLQ00001")).isEmpty();
	}

	@Test
	void errorSimuladoEnBdHaceRollbackEnS3YEnviaADlq() {
		TicketGeneracionMessage msg = crearMensaje("TKT-DLQ00002", "Evento Prueba DLQ BD");
		msg.setSimularError(true);
		msg.setTipoErrorSimulado("BD");

		assertThatThrownBy(() -> listener.procesarGeneracionTicket(msg))
				.isInstanceOf(AmqpRejectAndDontRequeueException.class)
				.hasMessageContaining("enviado a DLQ");

		verify(s3StorageService).subirTicket(any(TicketEntity.class), any(byte[].class));
		verify(s3StorageService).eliminarTicket(any(TicketEntity.class));
		assertThat(ticketRepository.findById("TKT-DLQ00002")).isEmpty();
	}

	@Test
	void falloRealDeS3EnviaMensajeADlqSinGuardarEnBd() {
		TicketGeneracionMessage msg = crearMensaje("TKT-DLQ00003", "Evento Fallo Real S3");
		doThrow(new RuntimeException("The specified bucket does not exist"))
				.when(s3StorageService).subirTicket(any(TicketEntity.class), any(byte[].class));

		assertThatThrownBy(() -> listener.procesarGeneracionTicket(msg))
				.isInstanceOf(AmqpRejectAndDontRequeueException.class)
				.hasMessageContaining("The specified bucket does not exist");

		assertThat(ticketRepository.findById("TKT-DLQ00003")).isEmpty();
	}

	private TicketGeneracionMessage crearMensaje(String ticketId, String evento) {
		TicketGeneracionMessage msg = new TicketGeneracionMessage();
		msg.setTicketId(ticketId);
		msg.setCodigoValidacion("VAL-TEST999999");
		msg.setEvento(evento);
		msg.setEventoSlug("concierto-rock-santiago");
		msg.setUsuario("Juan Perez");
		msg.setUsuarioSlug("juan-perez");
		msg.setCorreoUsuario("juan@duocuc.cl");
		msg.setLugar("Movistar Arena");
		msg.setFechaEvento("2026-12-20 21:00");
		msg.setCategoria("VIP");
		msg.setAsiento("A-12");
		msg.setCantidad(2);
		msg.setPrecioUnitario(new BigDecimal("45000.00"));
		msg.setPrecioTotal(new BigDecimal("90000.00"));
		msg.setFechaSolicitud("2026-12-14T15:00:00-03:00");
		return msg;
	}
}
