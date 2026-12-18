package org.donatrack.integracion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.EstadoAsignacionRealizada;
import org.donatrack.dominio.donacion.EstadoEnTraslado;
import org.donatrack.dominio.donacion.EstadoListaParaEntregar;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.integracion.broker.BrokerLogistica;
import org.donatrack.integracion.dto.EntregaResponse;
import org.donatrack.repository.DonacionesRepository;
import org.donatrack.service.NecesidadesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El polling persiste los cambios de Logística y respeta las transiciones válidas del dominio.
 */
class LogisticaPollingSincronizacionTest {

    private final BrokerLogistica broker = mock(BrokerLogistica.class);
    private final DonacionesRepository donacionesRepository = mock(DonacionesRepository.class);
    private final NotificacionesClient notificacionesClient = mock(NotificacionesClient.class);
    private final LogisticaPollingScheduler scheduler = new LogisticaPollingScheduler(
            broker, donacionesRepository, notificacionesClient, mock(IncentivosClient.class),
            mock(DestinatarioResolver.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), mock(NecesidadesService.class));

    private Donacion donacion;

    @BeforeEach
    void donacionAsignada() {
        donacion = new Donacion(null, new ArrayList<>());
        donacion.setEstadoDonacion(new EstadoAsignacionRealizada());
        when(donacionesRepository.findById(7L)).thenReturn(Optional.of(donacion));
    }

    @Test
    void guardaElNuevoEstadoDeLaDonacion() {
        donacion.setEstadoDonacion(new EstadoListaParaEntregar());
        when(broker.listarEntregas()).thenReturn(List.of(entrega("EN_TRASLADO", null)));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.EN_TRASLADO);
        assertThat(donacion.getEstadoDonacion().getDate()).isNotNull();
        assertThat(donacion.getHistorialEstados()).contains(donacion.getEstadoDonacion());
        verify(donacionesRepository).save(donacion);
    }

    @Test
    void alEntregarseCopiaLaFotoDelComprobante() {
        donacion.setEstadoDonacion(new EstadoEnTraslado());
        when(broker.listarEntregas()).thenReturn(List.of(entrega("ENTREGADA", "https://fotos/entrega-7.jpg")));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ENTREGADA);
        assertThat(donacion.getEstadoDonacion().getDate()).isNotNull();
        assertThat(donacion.getHistorialEstados()).contains(donacion.getEstadoDonacion());
        assertThat(donacion.getFotoEntrega()).isEqualTo("https://fotos/entrega-7.jpg");
        verify(donacionesRepository).save(donacion);
    }

    @Test
    void alFallarLaEntregaRegistraLaFechaDelEstado() {
        donacion.setEstadoDonacion(new EstadoEnTraslado());
        when(broker.listarEntregas()).thenReturn(List.of(entrega("NO_RECIBIDA", null)));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ENTREGA_FALLIDA);
        assertThat(donacion.getEstadoDonacion().getDate()).isNotNull();
        assertThat(donacion.getHistorialEstados()).contains(donacion.getEstadoDonacion());
        verify(donacionesRepository).save(donacion);
    }

    @Test
    void ignoraUnaTransicionDeLogisticaQueNoEsValida() {
        when(broker.listarEntregas()).thenReturn(List.of(entrega("EN_TRASLADO", null)));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ASIGNACION_REALIZADA);
        verify(donacionesRepository, never()).save(donacion);
        verifyNoInteractions(notificacionesClient);
    }

    private EntregaResponse entrega(String estado, String fotoUrl) {
        EntregaResponse entrega = new EntregaResponse();
        entrega.setId("1");
        entrega.setDonacionId("7");
        entrega.setEstado(estado);
        entrega.setFotoComprobanteUrl(fotoUrl);
        return entrega;
    }
}
