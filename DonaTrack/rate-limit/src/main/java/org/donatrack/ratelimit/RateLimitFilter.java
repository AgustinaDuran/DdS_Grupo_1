package org.donatrack.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Rate limiting con el algoritmo token bucket (Bucket4j).
 *
 * <p>Cada cliente tiene un bucket con {@code limite} fichas que se recarga por completo cada {@code ventana}.
 * Cada solicitud consume una ficha. Si no quedan, responde 429 con Retry-After.
 *
 * <p>Clave del cliente:
 * <ul>
 *   <li>{@code usr:<sub>} si la solicitud trae un JWT válido. El front llama al backend desde su servidor,
 *       así que todas las solicitudes llegan desde la misma IP: limitar solo por IP haría que todos
 *       los usuarios compartan el mismo cupo.</li>
 *   <li>{@code ip:<ip>} si es anónima.</li>
 * </ul>
 *
 * <p>El orden 0 lo ubica después del filtro de Spring Security (orden -100), así que el usuario ya está
 * autenticado cuando se calcula la clave. Las solicitudes rechazadas con 401/403 no llegan hasta acá.
 */
@Component
@Order(0)
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitFilter extends OncePerRequestFilter {

    static final String CODIGO = "DEMASIADAS_SOLICITUDES";
    static final String METRICA_RECHAZOS = "donatrack.ratelimit.rechazos";

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final RateLimitProperties propiedades;
    private final MeterRegistry meterRegistry;
    private final Cache<String, Bucket> buckets;
    private final AntPathMatcher matcher = new AntPathMatcher();

    @Autowired
    public RateLimitFilter(RateLimitProperties propiedades, ObjectProvider<MeterRegistry> meterRegistry) {
        this(propiedades, meterRegistry.getIfAvailable());
    }

    RateLimitFilter(RateLimitProperties propiedades, MeterRegistry meterRegistry) {
        this.propiedades = propiedades;
        this.meterRegistry = meterRegistry;
        // Si un cliente no hace solicitudes durante una ventana entera, su bucket ya estaría lleno:
        // descartarlo no cambia nada y evita que el mapa crezca sin límite.
        this.buckets = Caffeine.newBuilder()
                .expireAfterAccess(propiedades.getVentana())
                .maximumSize(100_000)
                .build();
        // Configuración efectiva al arrancar: permite confirmar en Grafana qué límite tiene cada servicio.
        log.info("Rate limit: habilitado={}, límite={}, ventana={}, rutasExcluidas={}, rutasInternas={}",
                propiedades.isEnabled(), propiedades.getLimite(), propiedades.getVentana(),
                propiedades.getExcluirRutas(), propiedades.getRutasInternas());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!propiedades.isEnabled()) {
            return true;
        }
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        return Stream.concat(propiedades.getExcluirRutas().stream(), propiedades.getRutasInternas().stream())
                .anyMatch(patron -> matcher.match(patron, ruta));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String clave = claveDelCliente(request);
        Bucket bucket = buckets.get(clave, k -> nuevoBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        escribirHeaders(response, probe);

        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }

        long reintentarEn = segundos(probe.getNanosToWaitForRefill());
        log.warn("Rate limit excedido: cliente={} {} {} (reintentar en {}s)",
                clave, request.getMethod(), request.getRequestURI(), reintentarEn);
        contarRechazo(clave);

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(reintentarEn));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Misma forma que ErrorDTO (status, codigo, mensaje): el front ya muestra "mensaje" en los 4xx.
        response.getWriter().write("{\"status\":429,\"codigo\":\"" + CODIGO + "\",\"mensaje\":\""
                + mensaje(reintentarEn) + "\"}");
    }

    private String claveDelCliente(HttpServletRequest request) {
        // Spring Security devuelve null para el usuario anónimo, así que acá solo entra un JWT válido.
        Principal usuario = request.getUserPrincipal();
        if (usuario != null && usuario.getName() != null) {
            return "usr:" + usuario.getName();
        }
        return "ip:" + ipDelCliente(request);
    }

    private String ipDelCliente(HttpServletRequest request) {
        if (propiedades.isConfiarXForwardedFor()) {
            String reenviada = request.getHeader("X-Forwarded-For");
            if (reenviada != null && !reenviada.isBlank()) {
                return reenviada.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private Bucket nuevoBucket() {
        long limite = propiedades.getLimite();
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limite)
                        .refillIntervally(limite, propiedades.getVentana())
                        .build())
                .build();
    }

    /** Headers estándar del draft IETF "RateLimit header fields" (draft-7), los mismos que express-rate-limit. */
    private void escribirHeaders(HttpServletResponse response, ConsumptionProbe probe) {
        long limite = propiedades.getLimite();
        long ventana = propiedades.getVentana().toSeconds();
        response.setHeader("RateLimit-Policy", limite + ";w=" + ventana);
        response.setHeader("RateLimit", "limit=" + limite
                + ", remaining=" + probe.getRemainingTokens()
                + ", reset=" + segundos(probe.getNanosToWaitForReset()));
    }

    private void contarRechazo(String clave) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder(METRICA_RECHAZOS)
                .description("Solicitudes rechazadas con 429 por el rate limiting")
                .tag("tipo", clave.startsWith("usr:") ? "usuario" : "ip")
                .register(meterRegistry)
                .increment();
    }

    private static String mensaje(long segundos) {
        return "Demasiadas solicitudes. Esperá " + segundos + (segundos == 1 ? " segundo" : " segundos")
                + " y volvé a intentar.";
    }

    /** Nanosegundos a segundos, redondeando hacia arriba (nunca 0 si todavía hay que esperar). */
    private static long segundos(long nanos) {
        return nanos <= 0 ? 0 : Math.max(1, (nanos + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1));
    }
}
