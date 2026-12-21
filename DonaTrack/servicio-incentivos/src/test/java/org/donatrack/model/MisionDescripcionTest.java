package org.donatrack.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MisionDescripcionTest {

    @Test
    void laDescripcionMuestraElObjetivoEnLugarDeLaX() {
        assertEquals("Completa donaciones durante 3 meses consecutivos",
                new MisionRacha("Completa donaciones durante X meses consecutivos", null, 3).GetDescripcion());
        assertEquals("Donar a 6 subcategorías diferentes",
                new MisionCompletitud("Donar a X subcategorías diferentes", null, 6).GetDescripcion());
        assertEquals("Realizar una donación que supere 20 cantidad de bienes",
                new MisionHabilDonador("Realizar una donación que supere X cantidad de bienes", null, 20).GetDescripcion());
        assertEquals("Realizar 10 donaciones exitosas",
                new MisionDonacionesExitosas("Realizar X donaciones exitosas", null, 10).GetDescripcion());
    }
}
