package org.donatrack.dominio.usuario.persona;

import java.util.Locale;

/**
 * Documento con el que se identifica una persona humana. El pasaporte permite registrar
 * donantes extranjeros que no tienen DNI argentino.
 */
public enum TipoDocumento {
    DNI("^\\d{6,9}$", "El DNI debe tener entre 6 y 9 números, sin letras."),
    PASAPORTE("^[A-Z0-9]{5,20}$", "El pasaporte debe tener entre 5 y 20 letras o números.");

    private final String formato;
    private final String mensajeFormatoInvalido;

    TipoDocumento(String formato, String mensajeFormatoInvalido) {
        this.formato = formato;
        this.mensajeFormatoInvalido = mensajeFormatoInvalido;
    }

    /**
     * Normaliza el número según el tipo (sin puntos, espacios ni guiones; el pasaporte en mayúsculas)
     * y lo valida. Devuelve {@code null} si no se informó número.
     */
    public String normalizar(String numero) {
        if (numero == null || numero.isBlank()) {
            return null;
        }
        String normalizado = numero.replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
        if (!normalizado.matches(formato)) {
            throw new IllegalArgumentException(mensajeFormatoInvalido);
        }
        return normalizado;
    }

    /** "dni", "Pasaporte", "PAS"... → tipo. Sin valor se asume DNI. */
    public static TipoDocumento desde(String valor) {
        if (valor == null || valor.isBlank()) {
            return DNI;
        }
        String normalizado = valor.trim().toUpperCase(Locale.ROOT);
        if (normalizado.equals("PAS") || normalizado.equals("PASAPORTE") || normalizado.equals("PASSPORT")) {
            return PASAPORTE;
        }
        if (normalizado.equals("DNI")) {
            return DNI;
        }
        throw new IllegalArgumentException("Tipo de documento inválido: '" + valor
                + "'. Valores admitidos: DNI, PASAPORTE.");
    }
}
