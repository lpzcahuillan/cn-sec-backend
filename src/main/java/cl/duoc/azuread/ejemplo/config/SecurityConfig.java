package cl.duoc.azuread.ejemplo.config;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);
	private static final String RUT_CLAIM = "extension_RUT";

	@Value("${app.security.enabled:true}")
	private boolean securityEnabled;

	@Value("${app.security.require-rut-claim:false}")
	private boolean requireRutClaim;

	@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
	private String issuerUri;

	@Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}")
	private String jwkSetUri;

	@Value("${app.security.jwt.audience:}")
	private String expectedAudience;

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		http.csrf(csrf -> csrf.disable())
				.cors(Customizer.withDefaults())
				.sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

		if (!securityEnabled) {
			log.warn("ATENCION: Spring Security esta DESACTIVADO (app.security.enabled=false). "
					+ "Usar solo para pruebas iniciales sin JWT; activar antes de la entrega final.");
			http.authorizeHttpRequests(auth -> auth
					.requestMatchers("/api/tickets/**").permitAll()
					.anyRequest().denyAll());
			return http.build();
		}

		JwtAuthenticationConverter jwtAuthConverter = new JwtAuthenticationConverter();
		jwtAuthConverter.setJwtGrantedAuthoritiesConverter(new RolesClaimConverter());

		http.authorizeHttpRequests(auth -> auth
				.requestMatchers("/api/tickets/**").authenticated()
				.anyRequest().denyAll())
				.oauth2ResourceServer(oauth2 -> oauth2
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthConverter)));

		log.info("Spring Security OAuth2 Resource Server ACTIVADO. Issuer esperado: {}", issuerUri);
		return http.build();
	}

	@Bean
	JwtDecoder jwtDecoder() {
		NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();

		List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
		validators.add(JwtValidators.createDefaultWithIssuer(issuerUri));

		if (expectedAudience != null && !expectedAudience.isBlank()) {
			String configuredAud = expectedAudience.trim();
			validators.add(token -> {
				List<String> audiences = token.getAudience();
				if (audiences != null && audiences.contains(configuredAud)) {
					return OAuth2TokenValidatorResult.success();
				}
				return OAuth2TokenValidatorResult.failure(
						new OAuth2Error("invalid_token", "Audience (aud) invalida; se esperaba: " + configuredAud, null));
			});
		}

		if (requireRutClaim) {
			validators.add(token -> {
				if (!token.hasClaim(RUT_CLAIM)) {
					return OAuth2TokenValidatorResult.failure(
							new OAuth2Error("invalid_token", "Falta el claim obligatorio: " + RUT_CLAIM, null));
				}
				return OAuth2TokenValidatorResult.success();
			});
		}

		jwtDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
		return jwtDecoder;
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOriginPatterns(List.of("*"));
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("*"));
		config.setExposedHeaders(List.of("Content-Disposition", "X-Tickets-Count", "X-Ticket-Ids"));

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}
}
