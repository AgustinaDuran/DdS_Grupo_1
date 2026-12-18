package org.donatrack.integracion.broker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.donatrack.integracion.dto.DepositoRequest;
import org.donatrack.repository.LogisticaRegistroPendienteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class LogisticaReintentoService {

    private static final Logger log = LoggerFactory.getLogger(LogisticaReintentoService.class);

    private final BrokerLogistica brokerLogistica;
    private final LogisticaRegistroPendienteRepository pendientesRepository;
    private final ObjectMapper objectMapper;

    public LogisticaReintentoService(BrokerLogistica brokerLogistica,
                                     LogisticaRegistroPendienteRepository pendientesRepository,
                                     ObjectMapper objectMapper) {
        this.brokerLogistica = brokerLogistica;
        this.pendientesRepository = pendientesRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void registrar(DepositoRequest request) {
        request.getEntregas().forEach(entrega -> {
            if (entrega.getIdempotencyKey() == null || entrega.getIdempotencyKey().isBlank()) {
                entrega.setIdempotencyKey(UUID.randomUUID().toString());
            }
        });

        if (brokerLogistica.registrarEntregas(request)) {
            return;
        }

        try {
            LocalDateTime ahora = LocalDateTime.now();
            LogisticaRegistroPendiente pendiente = new LogisticaRegistroPendiente(
                    objectMapper.writeValueAsString(request), ahora);
            pendientesRepository.save(pendiente);
            log.warn("Registro de logística pendiente para reintento: donaciones={}, próximo intento={}",
                    request.getEntregas().stream().map(entrega -> entrega.getDonacionId()).toList(),
                    pendiente.getProximoIntento());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo persistir la solicitud pendiente de logística.", e);
        }
    }

    @Scheduled(fixedDelayString = "${logistica.reintento.intervalo-ms:60000}")
    @Transactional
    public void reintentarPendientes() {
        List<LogisticaRegistroPendiente> pendientes = pendientesRepository
                .findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(LocalDateTime.now());

        for (LogisticaRegistroPendiente pendiente : pendientes) {
            reintentar(pendiente);
        }
    }

    private void reintentar(LogisticaRegistroPendiente pendiente) {
        DepositoRequest request;
        try {
            request = objectMapper.readValue(pendiente.getSolicitudJson(), DepositoRequest.class);
        } catch (JsonProcessingException e) {
            pendiente.programarReintento(LocalDateTime.now());
            pendientesRepository.save(pendiente);
            log.error("No se pudo reconstruir el registro de logística pendiente {}.", pendiente.getId(), e);
            return;
        }

        if (brokerLogistica.registrarEntregas(request)) {
            pendientesRepository.delete(pendiente);
            log.info("Registro de logística pendiente {} procesado correctamente.", pendiente.getId());
        } else {
            pendiente.programarReintento(LocalDateTime.now());
            pendientesRepository.save(pendiente);
            log.warn("Registro de logística pendiente {} continúa sin proveedor; intento={}, próximo intento={}",
                    pendiente.getId(), pendiente.getIntentos(), pendiente.getProximoIntento());
        }
    }
}
