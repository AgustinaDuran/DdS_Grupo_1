package org.donatrack.integracion.broker;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.donatrack.integracion.dto.DepositoRequest;
import org.donatrack.integracion.dto.EntregaRequest;
import org.donatrack.repository.LogisticaRegistroPendienteRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogisticaReintentoServiceTest {

    private final BrokerLogistica broker = mock(BrokerLogistica.class);
    private final LogisticaRegistroPendienteRepository repository = mock(LogisticaRegistroPendienteRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LogisticaReintentoService service =
            new LogisticaReintentoService(broker, repository, objectMapper);
    private final DepositoRequest request =
            new DepositoRequest(List.of(new EntregaRequest("42", "Calle 123")));

    @Test
    void persisteLaSolicitudCuandoTodosLosProveedoresFallan() {
        when(broker.registrarEntregas(request)).thenReturn(false);

        service.registrar(request);

        ArgumentCaptor<LogisticaRegistroPendiente> captor =
                ArgumentCaptor.forClass(LogisticaRegistroPendiente.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getIntentos()).isZero();
        assertThat(captor.getValue().getSolicitudJson()).contains("\"donacionId\":\"42\"");
        assertThat(captor.getValue().getSolicitudJson()).contains("\"idempotencyKey\":\"");
    }

    @Test
    void eliminaElPendienteCuandoUnReintentoTieneExito() {
        LocalDateTime ahora = LocalDateTime.now();
        LogisticaRegistroPendiente pendiente =
                new LogisticaRegistroPendiente(serializar(request), ahora.minusMinutes(2));
        when(repository.findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(any()))
                .thenReturn(List.of(pendiente));
        when(broker.registrarEntregas(any())).thenReturn(true);

        service.reintentarPendientes();

        verify(broker).registrarEntregas(any(DepositoRequest.class));
        verify(repository).delete(pendiente);
    }

    @Test
    void conservaLaClaveIdempotenteEntreElPrimerIntentoYElReintento() {
        when(broker.registrarEntregas(any())).thenReturn(false, true);

        service.registrar(request);
        ArgumentCaptor<LogisticaRegistroPendiente> pendienteCaptor =
                ArgumentCaptor.forClass(LogisticaRegistroPendiente.class);
        verify(repository).save(pendienteCaptor.capture());
        LogisticaRegistroPendiente pendiente = pendienteCaptor.getValue();
        when(repository.findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(any()))
                .thenReturn(List.of(pendiente));

        service.reintentarPendientes();

        ArgumentCaptor<DepositoRequest> requestCaptor = ArgumentCaptor.forClass(DepositoRequest.class);
        verify(broker, times(2)).registrarEntregas(requestCaptor.capture());
        assertThat(requestCaptor.getAllValues().get(0).getEntregas().get(0).getIdempotencyKey())
                .isEqualTo(requestCaptor.getAllValues().get(1).getEntregas().get(0).getIdempotencyKey());
    }

    @Test
    void reprogramaElPendienteConDemoraCrecienteCuandoSigueFallando() {
        LocalDateTime ahora = LocalDateTime.now();
        LogisticaRegistroPendiente pendiente =
                new LogisticaRegistroPendiente(serializar(request), ahora.minusMinutes(2));
        when(repository.findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(any()))
                .thenReturn(List.of(pendiente));
        when(broker.registrarEntregas(any())).thenReturn(false);

        service.reintentarPendientes();

        assertThat(pendiente.getIntentos()).isEqualTo(1);
        assertThat(pendiente.getProximoIntento()).isAfter(ahora);
        verify(repository).save(pendiente);
    }

    private String serializar(DepositoRequest depositoRequest) {
        try {
            return objectMapper.writeValueAsString(depositoRequest);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
