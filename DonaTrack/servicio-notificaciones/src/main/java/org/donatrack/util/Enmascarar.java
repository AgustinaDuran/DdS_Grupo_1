package org.donatrack.util;

/**
 * Enmascara datos de contacto antes de escribirlos en un log (Ley 25.326 de Protección de Datos
 * Personales). Los logs terminan en Loki/Grafana, donde los ve cualquiera con acceso al monitoreo:
 * alcanza con poder distinguir un destinatario de otro, no hace falta el dato completo.
 *
 * <ul>
 *   <li>Correo: {@code ana.perez@mail.com} -> {@code a***@mail.com}</li>
 *   <li>Teléfono u otro valor: {@code +54 11 5555-5555} -> {@code ***5555}</li>
 * </ul>
 */
public final class Enmascarar {

    private Enmascarar() {
    }

    public static String contacto(String valor) {
        if (valor == null || valor.isBlank()) {
            return "desconocido";
        }
        String limpio = valor.trim();
        int arroba = limpio.indexOf('@');
        if (arroba > 0) {
            return limpio.charAt(0) + "***" + limpio.substring(arroba);
        }
        return limpio.length() <= 4 ? "***" : "***" + limpio.substring(limpio.length() - 4);
    }
}
