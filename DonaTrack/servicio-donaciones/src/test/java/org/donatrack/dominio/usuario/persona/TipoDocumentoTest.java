package org.donatrack.dominio.usuario.persona;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TipoDocumentoTest {

    @Test
    void elDniSeNormalizaSinPuntos() {
        assertEquals("12345678", TipoDocumento.DNI.normalizar("12.345.678"));
    }

    @Test
    void elDniNoAdmiteLetras() {
        assertThrows(IllegalArgumentException.class, () -> TipoDocumento.DNI.normalizar("AB123456"));
    }

    @Test
    void elPasaporteAdmiteLetrasYSeGuardaEnMayusculas() {
        assertEquals("AAB123456", TipoDocumento.PASAPORTE.normalizar("aab 123456"));
    }

    @Test
    void elPasaporteNoAdmiteSimbolos() {
        assertThrows(IllegalArgumentException.class, () -> TipoDocumento.PASAPORTE.normalizar("AB#123"));
    }

    @Test
    void sinNumeroNoHayDocumento() {
        assertNull(TipoDocumento.PASAPORTE.normalizar("  "));
    }

    @Test
    void seLeeElTipoDelCsv() {
        assertEquals(TipoDocumento.DNI, TipoDocumento.desde(null));
        assertEquals(TipoDocumento.DNI, TipoDocumento.desde("dni"));
        assertEquals(TipoDocumento.PASAPORTE, TipoDocumento.desde("Pasaporte"));
        assertEquals(TipoDocumento.PASAPORTE, TipoDocumento.desde("PAS"));
        assertThrows(IllegalArgumentException.class, () -> TipoDocumento.desde("CUIT"));
    }

    @Test
    void lasPersonasCargadasAntesDelTipoTienenDni() {
        Persona persona = new Persona("Ana", "Pérez", 30, "12345678", "F", "Calle 1", null);
        assertEquals(TipoDocumento.DNI, persona.getTipoDocumento());

        Persona extranjera = new Persona("John", "Smith", 40, TipoDocumento.PASAPORTE, "AAB123456", null, "Calle 2", null);
        assertEquals(TipoDocumento.PASAPORTE, extranjera.getTipoDocumento());
        assertEquals("AAB123456", extranjera.getNumeroDocumento());
    }
}
