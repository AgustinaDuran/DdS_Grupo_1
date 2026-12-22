package org.donatrack.dominio.donacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CodigoSeguimientoTest {

    @Test
    void generaDiezCaracteresDelAlfabetoSinCaracteresAmbiguos() {
        for (int i = 0; i < 200; i++) {
            String codigo = CodigoSeguimiento.generar();
            assertThat(codigo).hasSize(CodigoSeguimiento.LONGITUD).matches("[A-HJKMNP-Z2-9]+");
            assertThat(codigo).doesNotContain("0", "O", "1", "I", "L");
        }
    }

    @Test
    void noRepiteCodigosEnMilGeneraciones() {
        Set<String> codigos = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            codigos.add(CodigoSeguimiento.generar());
        }
        assertThat(codigos).hasSize(1000);
    }

    @Test
    void normalizaMinusculasEspaciosYGuiones() {
        assertThat(CodigoSeguimiento.normalizar(" k7q2-m9xd 4p ")).isEqualTo("K7Q2M9XD4P");
        assertThat(CodigoSeguimiento.normalizar(null)).isEmpty();
    }

    @Test
    void laDonacionRecibeCodigoAlInsertarseYNoLoCambiaDespues() {
        Donacion donacion = new Donacion(null, new java.util.ArrayList<>());
        donacion.asignarCodigoSeguimiento();
        String codigo = donacion.getCodigoSeguimiento();

        donacion.asignarCodigoSeguimiento();

        assertThat(codigo).hasSize(CodigoSeguimiento.LONGITUD);
        assertThat(donacion.getCodigoSeguimiento()).isEqualTo(codigo);
    }
}
