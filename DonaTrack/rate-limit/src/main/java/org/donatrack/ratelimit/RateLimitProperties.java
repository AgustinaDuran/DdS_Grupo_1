package org.donatrack.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Configuración del rate limiting (prefijo {@code donatrack.rate-limit}).
 * Un único límite por cliente: {@code limite} solicitudes cada {@code ventana}.
 */
@ConfigurationProperties("donatrack.rate-limit")
public class RateLimitProperties {

    /** Apaga el filtro sin tocar código (por ejemplo, para pruebas de carga). */
    private boolean enabled = true;

    /** Cantidad de solicitudes permitidas por cliente dentro de la ventana. */
    private long limite = 200;

    /** Duración de la ventana. Al cumplirse, el cliente vuelve a tener {@code limite} solicitudes. */
    private Duration ventana = Duration.ofMinutes(5);

    /**
     * Si es true, la IP del cliente anónimo sale del primer valor de X-Forwarded-For
     * (lo completan Caddy y el servidor del front). Si es false, se usa la IP de la conexión.
     */
    private boolean confiarXForwardedFor = true;

    /**
     * Rutas que nunca se limitan (patrones Ant). Los healthchecks tienen que quedar afuera:
     * si Docker recibiera un 429 marcaría el contenedor como unhealthy y lo reiniciaría.
     */
    private List<String> excluirRutas = new ArrayList<>(List.of(
            "/actuator/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**"));

    /**
     * Rutas que usan otros servicios de DonaTrack sin token (servicio a servicio) y que no se pueden cortar,
     * porque todas llegan desde la IP del mismo contenedor y el que llama no reintenta.
     * Se suman a {@code excluirRutas} sin tener que repetir los valores por defecto.
     */
    private List<String> rutasInternas = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getLimite() {
        return limite;
    }

    public void setLimite(long limite) {
        this.limite = limite;
    }

    public Duration getVentana() {
        return ventana;
    }

    public void setVentana(Duration ventana) {
        this.ventana = ventana;
    }

    public boolean isConfiarXForwardedFor() {
        return confiarXForwardedFor;
    }

    public void setConfiarXForwardedFor(boolean confiarXForwardedFor) {
        this.confiarXForwardedFor = confiarXForwardedFor;
    }

    public List<String> getExcluirRutas() {
        return excluirRutas;
    }

    public void setExcluirRutas(List<String> excluirRutas) {
        this.excluirRutas = excluirRutas;
    }

    public List<String> getRutasInternas() {
        return rutasInternas;
    }

    public void setRutasInternas(List<String> rutasInternas) {
        this.rutasInternas = rutasInternas;
    }
}
