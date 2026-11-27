package cl.duoc.azuread.ejemplo.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.azuread.ejemplo.model.Ticket;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

@Service
public class S3StorageService {

	private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);
	private static final String METADATA_PREFIX = "metadata/";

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

	public void subirTicket(Ticket ticket, byte[] pdfBytes) {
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
		log.info("PDF subido a S3: s3://{}/{} ({} bytes)", bucketName, ticket.getS3KeyPdf(), pdfBytes.length);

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
			log.info("Metadata JSON subida a S3: s3://{}/{}", bucketName, ticket.getS3KeyMetadata());
		} catch (IOException ex) {
			throw new IllegalStateException("Error al serializar metadata del ticket " + ticket.getId(), ex);
		}
	}

	public Optional<Ticket> obtenerTicketMetadata(String ticketId) {
		String metadataKey = METADATA_PREFIX + ticketId + ".json";
		try {
			GetObjectRequest getRequest = GetObjectRequest.builder()
					.bucket(bucketName)
					.key(metadataKey)
					.build();

			ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(getRequest);
			Ticket ticket = objectMapper.readValue(bytes.asByteArray(), Ticket.class);
			return Optional.of(ticket);
		} catch (NoSuchKeyException ex) {
			return Optional.empty();
		} catch (S3Exception ex) {
			if (ex.statusCode() == 404) {
				return Optional.empty();
			}
			throw ex;
		} catch (IOException ex) {
			throw new IllegalStateException("Error al leer metadata del ticket " + ticketId + " desde S3", ex);
		}
	}

	public List<Ticket> listarTodosLosTickets() {
		List<Ticket> tickets = new ArrayList<>();
		String continuationToken = null;

		do {
			ListObjectsV2Request.Builder reqBuilder = ListObjectsV2Request.builder()
					.bucket(bucketName)
					.prefix(METADATA_PREFIX);
			if (continuationToken != null) {
				reqBuilder.continuationToken(continuationToken);
			}

			ListObjectsV2Response response = s3Client.listObjectsV2(reqBuilder.build());
			for (S3Object obj : response.contents()) {
				if (obj.key() != null && obj.key().endsWith(".json")) {
					try {
						ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(
								GetObjectRequest.builder().bucket(bucketName).key(obj.key()).build());
						tickets.add(objectMapper.readValue(bytes.asByteArray(), Ticket.class));
					} catch (Exception ex) {
						log.warn("No se pudo leer el objeto de metadata {}: {}", obj.key(), ex.getMessage());
					}
				}
			}
			continuationToken = response.isTruncated() ? response.nextContinuationToken() : null;
		} while (continuationToken != null);

		return tickets;
	}

	public byte[] descargarPdf(String s3KeyPdf) {
		GetObjectRequest getRequest = GetObjectRequest.builder()
				.bucket(bucketName)
				.key(s3KeyPdf)
				.build();

		return s3Client.getObjectAsBytes(getRequest).asByteArray();
	}

	public void eliminarObjeto(String key) {
		if (key == null || key.isBlank()) {
			return;
		}
		DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
				.bucket(bucketName)
				.key(key)
				.build();
		s3Client.deleteObject(deleteRequest);
		log.info("Objeto eliminado de S3: s3://{}/{}", bucketName, key);
	}

	public void eliminarTicket(Ticket ticket) {
		eliminarObjeto(ticket.getS3KeyPdf());
		eliminarObjeto(ticket.getS3KeyMetadata());
	}
}
