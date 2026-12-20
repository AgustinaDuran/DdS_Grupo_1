package org.donatrack.dominio.donacion;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Código con el que cualquiera sigue una donación sin iniciar sesión (llega en los mails y figura
 * en el detalle). Es aleatorio para que no se puedan adivinar las donaciones de otras personas
 * probando números: 31^10 combinaciones. El alfabeto omite los caracteres que se confunden al
 * leerlos o dictarlos (0/O, 1/I/L).
 */
public final class CodigoSeguimiento {

    public static final String ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    public static final int LONGITUD = 10;

    private static final SecureRandom RANDOM = new SecureRandom();

    private CodigoSeguimiento() {}

    public static String generar() {
        StringBuilder codigo = new StringBuilder(LONGITUD);
        for (int i = 0; i < LONGITUD; i++) {
            codigo.append(ALFABETO.charAt(RANDOM.nextInt(ALFABETO.length())));
        }
        return codigo.toString();
    }

    /** Lo que escribió la persona, en mayúsculas y sin espacios ni guiones. */
    public static String normalizar(String valor) {
        return valor == null ? "" : valor.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
