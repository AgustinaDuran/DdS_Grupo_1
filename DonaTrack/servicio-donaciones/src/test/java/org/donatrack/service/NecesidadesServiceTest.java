package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.donatrack.dominio.necesidades.Necesidad;
import org.donatrack.dominio.necesidades.NecesidadExtraordinaria;
import org.donatrack.dominio.necesidades.NecesidadRecurrente;
import org.donatrack.dominio.necesidades.Periodo;
import org.donatrack.dominio.necesidades.TipoPeriodo;
import org.donatrack.repository.NecesidadesRepository;
import org.junit.jupiter.api.Test;

class NecesidadesServiceTest {

    private final NecesidadesRepository repository = mock(NecesidadesRepository.class);
    private final NecesidadesService service = new NecesidadesService(repository, null, null);

    @Test
    void reparteLaEntregaEnOrdenYMarcaSatisfechaAlCubrirLaCantidad() {
        Necesidad primera = necesidad(1L, 3);
        Necesidad segunda = necesidad(2L, 4);
        when(repository.buscarPorEntidadYSubcategoria(8L, 12L)).thenReturn(List.of(primera, segunda));

        service.registrarEntregaConfirmada(8L, 12L, 5, LocalDate.of(2026, 12, 18));

        assertThat(primera.isActiva()).isFalse();
        assertThat(primera.getCantidadSatisfecha()).isEqualTo(3);
        assertThat(segunda.isActiva()).isTrue();
        assertThat(segunda.getCantidadSatisfecha()).isEqualTo(2);
        verify(repository).saveAll(List.of(primera, segunda));
    }

    @Test
    void acumulaEntregasParcialesHastaSatisfacerLaNecesidad() {
        Necesidad necesidad = necesidad(1L, 5);
        when(repository.buscarPorEntidadYSubcategoria(8L, 12L)).thenReturn(List.of(necesidad));

        service.registrarEntregaConfirmada(8L, 12L, 2, LocalDate.of(2026, 12, 17));
        assertThat(necesidad.isActiva()).isTrue();
        assertThat(necesidad.getCantidadSatisfecha()).isEqualTo(2);

        service.registrarEntregaConfirmada(8L, 12L, 3, LocalDate.of(2026, 12, 18));

        assertThat(necesidad.isActiva()).isFalse();
        assertThat(necesidad.getCantidadSatisfecha()).isEqualTo(5);
    }

    @Test
    void reiniciaLaNecesidadRecurrenteAlVencerSuPeriodoCalendario() {
        NecesidadRecurrente necesidad = new NecesidadRecurrente(
                null, null, "Agua", 2, true, new Periodo(TipoPeriodo.MES, 1));
        LocalDate finDeMes = LocalDate.of(2026, 3, 31);

        necesidad.registrarEntrega(2, finDeMes);

        assertThat(necesidad.isActiva()).isFalse();
        assertThat(necesidad.evaluarPeriodo(LocalDate.of(2026, 4, 29))).isFalse();
        assertThat(necesidad.evaluarPeriodo(LocalDate.of(2026, 4, 30))).isTrue();
        assertThat(necesidad.isActiva()).isTrue();
        assertThat(necesidad.getCantidadSatisfecha()).isZero();
    }

    private Necesidad necesidad(Long id, int cantidad) {
        Necesidad necesidad = new NecesidadExtraordinaria(null, null, "Alimentos", cantidad, true, "Urgente");
        necesidad.setId(id);
        return necesidad;
    }
}
