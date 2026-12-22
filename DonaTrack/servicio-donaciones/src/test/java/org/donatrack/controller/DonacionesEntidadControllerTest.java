package org.donatrack.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.service.AsignacionesService;
import org.donatrack.service.EntidadesBeneficiariasService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DonacionesEntidadControllerTest {

    @Test
    void entidadNoPuedeConsultarDonacionesDeOtraEntidad() {
        AsignacionesService asignaciones = mock(AsignacionesService.class);
        EntidadesBeneficiariasService entidades = mock(EntidadesBeneficiariasService.class);
        EntidadBeneficiaria propia = mock(EntidadBeneficiaria.class);
        when(entidades.obtenerPorIdentidad("subject-1")).thenReturn(propia);
        when(propia.getId()).thenReturn(27L);

        DonacionesEntidadController controller = new DonacionesEntidadController(asignaciones, entidades);
        JwtAuthenticationToken autenticacion = new JwtAuthenticationToken(
                Jwt.withTokenValue("token").header("alg", "none").subject("subject-1").build());

        var response = controller.obtenerDonaciones(28L, List.of(), 0, 20, autenticacion);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(asignaciones);
    }
}
