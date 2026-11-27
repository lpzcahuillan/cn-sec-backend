package cl.duoc.azuread.ejemplo.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public class RolesClaimConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

	@Override
	public Collection<GrantedAuthority> convert(Jwt jwt) {
		Set<String> authorities = new LinkedHashSet<>();

		// 1) Claim personalizado de Azure AD B2C User Flow (ej: "ADMIN,USER")
		String extensionRoles = jwt.getClaimAsString("extension_Roles");
		if (extensionRoles != null && !extensionRoles.isBlank()) {
			Arrays.stream(extensionRoles.split(","))
					.map(String::trim)
					.filter(r -> !r.isEmpty())
					.map(r -> "ROLE_" + r.toUpperCase(Locale.ROOT))
					.forEach(authorities::add);
		}

		// 2) Claim estandar "roles" de Entra ID / Azure AD (Client Credentials App Roles)
		List<String> standardRoles = jwt.getClaimAsStringList("roles");
		if (standardRoles != null) {
			standardRoles.stream()
					.filter(r -> r != null && !r.isBlank())
					.map(r -> "ROLE_" + r.trim().toUpperCase(Locale.ROOT))
					.forEach(authorities::add);
		}

		// 3) Scopes OAuth2 ("scp") si estan presentes
		String scopes = jwt.getClaimAsString("scp");
		if (scopes != null && !scopes.isBlank()) {
			Arrays.stream(scopes.split(" "))
					.map(String::trim)
					.filter(s -> !s.isEmpty())
					.map(s -> "SCOPE_" + s)
					.forEach(authorities::add);
		}

		return new ArrayList<>(authorities).stream()
				.map(SimpleGrantedAuthority::new)
				.collect(Collectors.toList());
	}
}
