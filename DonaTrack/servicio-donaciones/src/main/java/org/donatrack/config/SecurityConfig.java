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
                        .requestMatchers(HttpMethod.POST, "/api/entidades-beneficiarias").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/entidades-beneficiarias/por-identidad/**")
                            .hasAnyRole("ENTIDAD", "ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/api/categorias/**",
                                "/api/subcategorias/**",
                                "/api/entidades-beneficiarias/**",
                                "/api/donaciones/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/donantes/por-identidad/**")
                            .hasAnyRole("DONANTE", "ADMIN")
                        .requestMatchers("/api/necesidades/**").hasAnyRole("ENTIDAD", "ADMIN")
                        .requestMatchers("/api/donantes/**", "/api/bienes/**", "/api/donaciones/**")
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
