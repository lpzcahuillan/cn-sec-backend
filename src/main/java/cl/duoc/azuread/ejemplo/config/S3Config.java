package cl.duoc.azuread.ejemplo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
public class S3Config {

	private static final Logger log = LoggerFactory.getLogger(S3Config.class);

	@Value("${aws.s3.region:us-east-1}")
	private String region;

	@Value("${aws.access-key:}")
	private String accessKey;

	@Value("${aws.secret-key:}")
	private String secretKey;

	@Value("${aws.session-token:}")
	private String sessionToken;

	@Bean
	public S3Client s3Client() {
		AwsCredentialsProvider credentialsProvider;

		if (accessKey != null && !accessKey.isBlank() && secretKey != null && !secretKey.isBlank()) {
			if (sessionToken != null && !sessionToken.isBlank()) {
				log.info("Configurando S3Client en region {} con credenciales temporales (AWS Academy / STS)", region);
				credentialsProvider = StaticCredentialsProvider
						.create(AwsSessionCredentials.create(accessKey.trim(), secretKey.trim(), sessionToken.trim()));
			} else {
				log.info("Configurando S3Client en region {} con credenciales estaticas", region);
				credentialsProvider = StaticCredentialsProvider
						.create(AwsBasicCredentials.create(accessKey.trim(), secretKey.trim()));
			}
		} else {
			log.info("Configurando S3Client en region {} con DefaultCredentialsProvider (IAM Role / entorno)", region);
			credentialsProvider = DefaultCredentialsProvider.create();
		}

		return S3Client.builder()
				.region(Region.of(region))
				.credentialsProvider(credentialsProvider)
				.build();
	}
}
