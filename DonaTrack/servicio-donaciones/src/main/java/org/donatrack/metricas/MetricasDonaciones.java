package org.donatrack.metricas;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.repository.DonacionesRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;


@Component
public class MetricasDonaciones {

    private static final Logger log = LoggerFactory.getLogger(MetricasDonaciones.class);

    private final DonacionesRepository donacionesRepository;
    private final Map<TipoEstado, AtomicLong> cantidadPorEstado = new EnumMap<>(TipoEstado.class);

    public MetricasDonaciones(DonacionesRepository donacionesRepository, MeterRegistry meterRegistry) {
        this.donacionesRepository = donacionesRepository;
        // Una serie por estado del enum (7 en total): cardinalidad fija.
        for (TipoEstado estado : TipoEstado.values()) {
            AtomicLong valor = new AtomicLong();
            cantidadPorEstado.put(estado, valor);
            Gauge.builder("donatrack.donaciones.por_estado", valor, AtomicLong::get)
                    .description("Donaciones que están actualmente en cada estado")
                    .tag("estado", estado.name())
                    .register(meterRegistry);
        }
    }

    @Scheduled(fixedDelayString = "${donaciones.metricas.intervalo-ms:30000}", initialDelay = 10000)
    public void actualizar() {
        try {
            Map<TipoEstado, Long> conteos = new EnumMap<>(TipoEstado.class);
            for (Object[] fila : donacionesRepository.contarPorEstado()) {
                conteos.put((TipoEstado) fila[0], (Long) fila[1]);
            }
            // Los estados sin donaciones no vienen en el GROUP BY: se ponen en 0.
            cantidadPorEstado.forEach((estado, valor) -> valor.set(conteos.getOrDefault(estado, 0L)));
        } catch (Exception e) {
            // Si la base no responde se mantienen los últimos valores; el panel "Servicios arriba" avisa.
            log.warn("No se pudieron actualizar las métricas de donaciones por estado: {}", e.getMessage());
        }
    }
}
