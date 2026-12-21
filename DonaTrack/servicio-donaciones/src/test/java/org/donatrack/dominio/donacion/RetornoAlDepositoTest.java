package org.donatrack.dominio.donacion;

import static org.assertj.core.api.Assertions.assertThat;

import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.junit.jupiter.api.Test;

// Entrega fallida -> En depósito (diagrama de estados de la Entrega 2).
class RetornoAlDepositoTest {

    @Test
    void retornarAlDepositoLiberaLaEntidadYConservaElIntentoEnElHistorial() {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(TipoEntidadBeneficiaria.COMEDOR, "Calle 1", null);
        Donacion donacion = new Donacion(null, null, null);
        donacion.siguiente(entidad);
        donacion.setEstadoDonacion(new EstadoEntregaFallida(entidad, "Tocamos timbre pero nadie respondió"));

        assertThat(donacion.esEstadoValido(TipoEstado.EN_DEPOSITO)).isTrue();
        donacion.siguiente();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.EN_DEPOSITO);
        assertThat(donacion.getEntidadAEntregar()).isNull();
        assertThat(donacion.getHistorialEstados())
                .filteredOn(estado -> estado instanceof EstadoEntregaFallida)
                .singleElement()
                .satisfies(estado -> {
                    EstadoEntregaFallida fallida = (EstadoEntregaFallida) estado;
                    assertThat(fallida.getEntidadBeneficiaria()).isSameAs(entidad);
                    assertThat(fallida.getJustificacion()).isEqualTo("Tocamos timbre pero nadie respondió");
                });
    }
}
