package cl.duoc.tickets.consumidor.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.tickets.consumidor.model.TicketEntity;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
public class S3StorageService {

	private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);

	private final S3Client s3Client;
	private final ObjectMapper objectMapper;
	private final String bucketName;

	public S3StorageService(S3Client s3Client, ObjectMapper objectMapper,
			@Value("${aws.s3.bucket:tickets-eventos-cdy2204}") String bucketName) {
		this.s3Client = s3Client;
		this.objectMapper = objectMapper;
		this.bucketName = bucketName;
	}

	public String getBucketName() {
		return bucketName;
	}

	public void subirTicket(TicketEntity ticket, byte[] pdfBytes) {
		Map<String, String> pdfMetadata = new HashMap<>();
		pdfMetadata.put("ticket-id", ticket.getId());
		pdfMetadata.put("evento", ticket.getEventoSlug());
		pdfMetadata.put("usuario", ticket.getUsuarioSlug());
		pdfMetadata.put("estado", ticket.getEstado());

		PutObjectRequest pdfRequest = PutObjectRequest.builder()
				.bucket(bucketName)
				.key(ticket.getS3KeyPdf())
				.contentType("application/pdf")
				.metadata(pdfMetadata)
				.build();

		s3Client.putObject(pdfRequest, RequestBody.fromBytes(pdfBytes));
		log.info("[MS-CONSUMIDOR] PDF subido a S3: s3://{}/{} ({} bytes)", bucketName, ticket.getS3KeyPdf(), pdfBytes.length);

		try {
			byte[] jsonBytes = objectMapper.writerWithDefaultPrettyPrinter()
					.writeValueAsString(ticket)
					.getBytes(StandardCharsets.UTF_8);

			PutObjectRequest metaRequest = PutObjectRequest.builder()
					.bucket(bucketName)
					.key(ticket.getS3KeyMetadata())
					.contentType("application/json")
					.build();

			s3Client.putObject(metaRequest, RequestBody.fromBytes(jsonBytes));
			log.info("[MS-CONSUMIDOR] Metadata JSON subida a S3: s3://{}/{}", bucketName, ticket.getS3KeyMetadata());
		} catch (IOException ex) {
			throw new IllegalStateException("Error serializando metadata JSON del ticket " + ticket.getId(), ex);
		}
	}

	public void eliminarTicket(TicketEntity ticket) {
		eliminarObjeto(ticket.getS3KeyPdf());
		eliminarObjeto(ticket.getS3KeyMetadata());
	}

	public void eliminarObjeto(String key) {
		if (key == null || key.isBlank()) {
			return;
		}
		try {
			s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucketName).key(key).build());
			log.info("[MS-CONSUMIDOR] Rollback S3: objeto eliminado s3://{}/{}", bucketName, key);
		} catch (Exception ex) {
			log.warn("[MS-CONSUMIDOR] No se pudo limpiar objeto S3 {} en rollback: {}", key, ex.getMessage());
		}
	}
}
