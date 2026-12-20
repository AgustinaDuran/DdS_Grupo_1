package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.donatrack.controller.dto.EstadisticasPublicasDTO;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.repository.DonacionesRepository;
import org.junit.jupiter.api.Test;

class EstadisticasPublicasServiceTest {

    @Test
    void cuentaLosUltimosTreintaDias() {
        ZoneId zona = ZoneId.of("America/Argentina/Buenos_Aires");
        LocalDateTime ahora = LocalDateTime.of(2026, 12, 20, 10, 0);
        Clock reloj = Clock.fixed(ahora.atZone(zona).toInstant(), zona);
        LocalDateTime desde = LocalDateTime.of(2026, 11, 20, 10, 0);

        DonacionesRepository repositorio = mock(DonacionesRepository.class);
        when(repositorio.countByFechaIngresoGreaterThanEqual(desde)).thenReturn(42L);
        when(repositorio.contarEntidadesConEstadoDesde(TipoEstado.ENTREGADA, desde)).thenReturn(7L);

        EstadisticasPublicasDTO estadisticas = new EstadisticasPublicasService(repositorio, reloj).obtener();

        assertThat(estadisticas).isEqualTo(new EstadisticasPublicasDTO(30, 42, 7));
    }
}
