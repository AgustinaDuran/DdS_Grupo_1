package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DonanteOwnershipServiceTest {

    private final DonanteIdentityClient identityClient = mock(DonanteIdentityClient.class);
    private final DonanteOwnershipService service = new DonanteOwnershipService(identityClient);

    @Test
    void permiteConsultarSoloElDonanteVinculadoAlSubject() {
        when(identityClient.buscarIdPorIdentidad("subject-1", "token-1")).thenReturn(27L);

        assertThat(service.puedeConsultar(27L, autenticacion("subject-1", "token-1"))).isTrue();
        assertThat(service.puedeConsultar(28L, autenticacion("subject-1", "token-1"))).isFalse();
        verify(identityClient, times(2)).buscarIdPorIdentidad("subject-1", "token-1");
    }

    @Test
    void permiteAlAdministradorConsultarCualquierDonanteSinResolverSuIdentidad() {
        JwtAuthenticationToken admin = new JwtAuthenticationToken(
                token("admin", "token-admin"), List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        assertThat(service.puedeConsultar(27L, admin)).isTrue();
        verifyNoInteractions(identityClient);
    }

    private JwtAuthenticationToken autenticacion(String subject, String tokenValue) {
        return new JwtAuthenticationToken(token(subject, tokenValue),
                List.of(new SimpleGrantedAuthority("ROLE_DONANTE")));
    }

    private Jwt token(String subject, String tokenValue) {
        return Jwt.withTokenValue(tokenValue)
                .header("alg", "none")
                .subject(subject)
                .build();
    }
}
