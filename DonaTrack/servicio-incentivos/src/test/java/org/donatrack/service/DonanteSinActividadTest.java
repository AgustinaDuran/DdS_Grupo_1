package org.donatrack.service;

import org.donatrack.controller.dto.MisionProgresoDTO;
import org.donatrack.controller.dto.PerfilAnaliticoDTO;
import org.donatrack.repository.DonanteRepository;
import org.donatrack.repository.RankingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Un donante que todavía no donó (por ejemplo, recién registrado con Google) no es un error: tiene su estado inicial. */
class DonanteSinActividadTest {

    private DonanteRepository donantes;
    private AnaliticaService service;

    @BeforeEach
    void preparar() {
        donantes = mock(DonanteRepository.class);
        when(donantes.findById("42")).thenReturn(Optional.empty());
        when(donantes.existsById("42")).thenReturn(false);
        service = new AnaliticaService(donantes, mock(RankingRepository.class), mock(AutomatizacionService.class));
    }

    @Test
    void elPerfilDeUnDonanteSinDonacionesEstaEnCero() {
        PerfilAnaliticoDTO perfil = service.ObtenerEstadisticasGenerales(42L);

        assertThat(perfil.donaciones).isEmpty();
        assertThat(perfil.impactoAcumulado).isZero();
        assertThat(perfil.totalOrganizacionesAyudadas).isZero();
        assertThat(perfil.posicionRanking).isZero();
        assertThat(perfil.categoriaActual).isNotBlank();
    }

    @Test
    void muestraLasMisionesDelPrimerNivelSinProgreso() {
        List<MisionProgresoDTO> misiones = service.ObtenerProgresoMisiones(42L);

        assertThat(misiones).isNotEmpty();
        assertThat(misiones).allSatisfy(mision -> assertThat(mision.progresoActual).isZero());
    }

    @Test
    void laVitrinaEstaVaciaYNoSeGuardaNada() {
        assertThat(service.ObtenerInsignias(42L)).isEmpty();
        verify(donantes, never()).save(any());
    }
}
