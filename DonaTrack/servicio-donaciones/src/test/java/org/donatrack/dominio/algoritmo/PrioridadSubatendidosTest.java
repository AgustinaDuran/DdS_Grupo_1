package org.donatrack.dominio.algoritmo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.EstadoEntregada;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.junit.jupiter.api.Test;

class PrioridadSubatendidosTest {

    @Test
    void cuentaEntregasRecientesConFechaEnElEstado() {
        Donacion donacionEntregada = new Donacion(null, new ArrayList<>());
        donacionEntregada.setEstadoDonacion(new EstadoEntregada(null));

        EntidadBeneficiaria entidadAtendida = mock(EntidadBeneficiaria.class);
        when(entidadAtendida.getDonacionesRecibidas()).thenReturn(List.of(donacionEntregada));
        EntidadBeneficiaria entidadSinEntregas = mock(EntidadBeneficiaria.class);
        when(entidadSinEntregas.getDonacionesRecibidas()).thenReturn(List.of());

        List<EntidadBeneficiaria> ranking = new PrioridadSubatendidos().generarRanking(
                null, List.of(entidadAtendida, entidadSinEntregas));

        assertThat(donacionEntregada.getEstadoDonacion().getDate()).isNotNull();
        assertThat(ranking).containsExactly(entidadSinEntregas, entidadAtendida);
    }
}
