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
    void unaEntregaPendienteConCamionDejaLaDonacionListaParaEntregar() {
        EntregaResponse planificada = entrega("PENDIENTE", null);
        planificada.setPatenteCamion("AB123CD");
        when(broker.listarEntregas()).thenReturn(List.of(planificada));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.LISTA_PARA_ENTREGAR);
        verify(donacionesRepository).save(donacion);
        verifyNoInteractions(notificacionesClient);
    }

    @Test
    void unaEntregaPendienteSinCamionNoCambiaNada() {
        when(broker.listarEntregas()).thenReturn(List.of(entrega("PENDIENTE", null)));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ASIGNACION_REALIZADA);
        verify(donacionesRepository, never()).save(donacion);
    }

    @Test
    void siLogisticaAvanzoVariosPasosEntreConsultasRecorreLosIntermedios() {
        // Asignada en Donaciones; en Logística la ruta se planificó, salió y se confirmó la
        // recepción antes del siguiente polling. Antes se descartaba y la donación quedaba trabada.
        when(broker.listarEntregas()).thenReturn(List.of(entrega("ENTREGADA", "https://fotos/entrega-7.jpg")));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ENTREGADA);
        assertThat(donacion.getHistorialEstados())
                .extracting(estado -> estado.getEstado())
                .containsSubsequence(TipoEstado.LISTA_PARA_ENTREGAR, TipoEstado.EN_TRASLADO, TipoEstado.ENTREGADA);
        assertThat(donacion.getFotoEntrega()).isEqualTo("https://fotos/entrega-7.jpg");
        verify(donacionesRepository).save(donacion);
    }

    @Test
    void unaEntregaNoRecibidaDesdeListaPasaPorEnTraslado() {
        donacion.setEstadoDonacion(new EstadoListaParaEntregar());
        when(broker.listarEntregas()).thenReturn(List.of(entrega("NO_RECIBIDA", null)));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.ENTREGA_FALLIDA);
        assertThat(donacion.getHistorialEstados())
                .extracting(estado -> estado.getEstado())
                .containsSubsequence(TipoEstado.EN_TRASLADO, TipoEstado.ENTREGA_FALLIDA);
    }

    @Test
    void ignoraUnaEntregaQueQuedoAtrasDelEstadoLocal() {
        donacion.setEstadoDonacion(new EstadoEnTraslado());
        EntregaResponse vieja = entrega("PENDIENTE", null);
        vieja.setPatenteCamion("AB123CD");
        when(broker.listarEntregas()).thenReturn(List.of(vieja));

        scheduler.sincronizarEventosDeLogistica();

        assertThat(donacion.getEstadoDonacion().getEstado()).isEqualTo(TipoEstado.EN_TRASLADO);
        verify(donacionesRepository, never()).save(donacion);
        verifyNoInteractions(notificacionesClient);
    }

    @Test
    void pasosHastaCubreLosSaltosDelRecorrido() {
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.ASIGNACION_REALIZADA, TipoEstado.EN_TRASLADO))
                .containsExactly(TipoEstado.LISTA_PARA_ENTREGAR, TipoEstado.EN_TRASLADO);
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.EN_TRASLADO, TipoEstado.ENTREGA_FALLIDA))
                .containsExactly(TipoEstado.ENTREGA_FALLIDA);
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.ASIGNACION_REALIZADA, TipoEstado.ENTREGA_FALLIDA))
                .containsExactly(TipoEstado.LISTA_PARA_ENTREGAR, TipoEstado.EN_TRASLADO, TipoEstado.ENTREGA_FALLIDA);
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.ENTREGADA, TipoEstado.EN_TRASLADO)).isEmpty();
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.EN_DEPOSITO, TipoEstado.ENTREGADA)).isEmpty();
        assertThat(LogisticaPollingScheduler.pasosHasta(TipoEstado.ENTREGA_FALLIDA, TipoEstado.ENTREGA_FALLIDA)).isEmpty();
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
