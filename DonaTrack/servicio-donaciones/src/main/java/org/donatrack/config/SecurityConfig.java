package org.donatrack.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .requestMatchers("/api/asignaciones/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/entidades-beneficiarias").permitAll()
                        .requestMatchers(HttpMethod.PATCH, "/api/entidades-beneficiarias/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/entidades-beneficiarias/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/entidades-beneficiarias/por-identidad/**")
                            .hasAnyRole("ENTIDAD", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/entidades-beneficiarias/*/donaciones")
                            .hasAnyRole("ENTIDAD", "ADMIN")
                        // Seguimiento público por código. Va antes de la regla de /api/donaciones/**:
                        // el resto de las donaciones solo se lee con sesión (antes se podían ver todas
                        // probando números).
                        .requestMatchers(HttpMethod.GET, "/api/donaciones/seguimiento/**").permitAll()
                        // Totales de la landing pública (sin datos personales).
                        .requestMatchers(HttpMethod.GET, "/api/estadisticas/publicas").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/donaciones/**")
                            .hasAnyRole("ADMIN", "DONANTE", "ENTIDAD")
                        .requestMatchers(HttpMethod.GET,
                                "/api/categorias/**",
                                "/api/subcategorias/**",
                                "/api/entidades-beneficiarias/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/donantes/por-identidad/**")
                            .hasAnyRole("DONANTE", "ADMIN")
                        // Alta del propio donante tras el primer ingreso con Google. Tiene que ir antes de
                        // "/api/donantes/**" (solo ADMIN): Spring aplica la primera regla que coincide.
                        .requestMatchers(HttpMethod.POST, "/api/donantes/por-identidad").hasRole("DONANTE")
                        .requestMatchers("/api/necesidades/**").hasAnyRole("ENTIDAD", "ADMIN")
                        // Leer categorías es público (regla GET de arriba); el ABM es solo de administración.
                        .requestMatchers("/api/donantes/**", "/api/bienes/**", "/api/donaciones/**",
                                "/api/categorias/**", "/api/subcategorias/**")
                            .hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
