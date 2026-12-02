package org.donatrack.service.email;

import org.donatrack.model.EnvioFallidoException;
import org.donatrack.util.Enmascarar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cliente de respaldo para cuando no hay credenciales de Brevo.
 * Permite que el servicio levante y se pueda probar sin una cuenta, pero
 * falla explicitamente: la notificacion queda FALLIDA con el motivo, en vez
 * de reportar un envio que nunca ocurrio.
 *
 * El texto del mensaje NO se loguea: el mail de bienvenida incluye la contraseña temporal
 * del donante y los logs se centralizan en Loki/Grafana. El mensaje completo queda guardado
 * en la notificación (base de notificaciones) para verificar el flujo.
 */
public class ClienteEmailNoConfigurado implements ClienteEmail {

    private static final Logger log = LoggerFactory.getLogger(ClienteEmailNoConfigurado.class);

    @Override
    public void enviar(String destino, String nombreDestinatario, String mensaje) {
        log.warn("[MAIL NO ENVIADO] destino: {} | nombre: {} | largo del mensaje: {} caracteres",
                Enmascarar.contacto(destino), nombreDestinatario, mensaje == null ? 0 : mensaje.length());

        throw new EnvioFallidoException(
                "Envio de mails deshabilitado: falta configurar BREVO_API_KEY y BREVO_REMITENTE.", null);
    }
}
