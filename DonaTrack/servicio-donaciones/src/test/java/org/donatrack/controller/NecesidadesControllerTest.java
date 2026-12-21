package org.donatrack.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.donatrack.controller.dto.Necesidad.CrearNecesidadDTO;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.donatrack.dominio.necesidades.Necesidad;
import org.donatrack.dominio.necesidades.NecesidadExtraordinaria;
import org.donatrack.repository.NecesidadesRepository;
import org.donatrack.service.EntidadesBeneficiariasService;
import org.donatrack.service.NecesidadesService;
import org.donatrack.service.excepciones.NecesidadSatisfechaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

// Baja de necesidades: solo las propias (o cualquiera si es admin) y solo si no se satisficieron.
class NecesidadesControllerTest {

    private final NecesidadesRepository repository = mock(NecesidadesRepository.class);
    private final EntidadesBeneficiariasService entidades = mock(EntidadesBeneficiariasService.class);
    private final NecesidadesService service = new NecesidadesService(repository, null, null);
    private final NecesidadesController controller = new NecesidadesController(service, entidades);

    private final EntidadBeneficiaria propia = entidad(1L);
    private final EntidadBeneficiaria ajena = entidad(2L);

    @BeforeEach
    void preparar() {
        when(entidades.obtenerPorIdentidad("sub-propia")).thenReturn(propia);
    }

    @Test
    void laEntidadDaDeBajaUnaNecesidadPropiaActiva() {
        Necesidad necesidad = necesidad(10L, propia, true);

        var respuesta = controller.eliminarNecesidad(10L, token("sub-propia"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(repository).delete(necesidad);
        assertThat(propia.getNecesidades()).doesNotContain(necesidad);
    }

    @Test
    void noPuedeDarDeBajaUnaNecesidadDeOtraEntidad() {
        Necesidad necesidad = necesidad(11L, ajena, true);

        var respuesta = controller.eliminarNecesidad(11L, token("sub-propia"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).delete(necesidad);
    }

    @Test
    void unaNecesidadSatisfechaNoSeDaDeBaja() {
        Necesidad necesidad = necesidad(12L, propia, false);

        assertThatThrownBy(() -> controller.eliminarNecesidad(12L, token("sub-propia")))
                .isInstanceOf(NecesidadSatisfechaException.class);
        verify(repository, never()).delete(necesidad);
    }

    @Test
    void elAdminPuedeDarDeBajaCualquierNecesidad() {
        Necesidad necesidad = necesidad(13L, ajena, true);
        JwtAuthenticationToken admin = new JwtAuthenticationToken(jwt("sub-admin"),
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        var respuesta = controller.eliminarNecesidad(13L, admin);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(repository).delete(necesidad);
    }

    @Test
    void laEntidadNoRegistraNecesidadesParaOtra() {
        CrearNecesidadDTO nueva = new CrearNecesidadDTO();
        nueva.setEntidadId(2L);

        var respuesta = controller.recibirNuevaNecesidad(nueva, token("sub-propia"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private Necesidad necesidad(Long id, EntidadBeneficiaria entidad, boolean activa) {
        Necesidad necesidad = new NecesidadExtraordinaria(entidad, null, "Sillas", 5, activa, "Mudanza");
        necesidad.setId(id);
        entidad.registrarNecesidad(necesidad);
        when(repository.findById(id)).thenReturn(Optional.of(necesidad));
        return necesidad;
    }

    private static JwtAuthenticationToken token(String sub) {
        return new JwtAuthenticationToken(jwt(sub));
    }

    private static Jwt jwt(String sub) {
        return Jwt.withTokenValue("token").header("alg", "none").subject(sub).build();
    }

    private static EntidadBeneficiaria entidad(Long id) {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(TipoEntidadBeneficiaria.COMEDOR, "Calle " + id, null);
        entidad.setId(id);
        return entidad;
    }
}
