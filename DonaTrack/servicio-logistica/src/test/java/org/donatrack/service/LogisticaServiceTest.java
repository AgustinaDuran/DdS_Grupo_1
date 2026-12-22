package org.donatrack.service;

import org.donatrack.controller.dto.CamionDTO;
import org.donatrack.controller.dto.EntregaEntranteDTO;
import org.donatrack.controller.dto.SolicitudOptimizadorDTO;
import org.donatrack.model.Camion;
import org.donatrack.model.Entrega;
import org.donatrack.model.EstadoEntrega;
import org.donatrack.model.EstadoPlanificacion;
import org.donatrack.model.RutaReparto;
import org.donatrack.repository.CamionRepository;
import org.donatrack.repository.EntregaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogisticaServiceTest {

    private final EntregaRepository entregaRepository = mock(EntregaRepository.class);
    private final LogisticaService service = new LogisticaService(
            entregaRepository, mock(CamionRepository.class), mock(MongoTemplate.class), WebClient.builder());

    @Test
    void noDuplicaUnaEntregaCuandoRecibeLaMismaClaveIdempotente() {
        EntregaEntranteDTO entrega = new EntregaEntranteDTO();
        entrega.setDonacionId("42");
        entrega.setDireccionDestino("Calle 123");
        entrega.setIdempotencyKey("solicitud-42");
        when(entregaRepository.existsByIdempotencyKey("solicitud-42")).thenReturn(true);

        service.registrarNuevasEntregas(List.of(entrega));

        verify(entregaRepository).existsByIdempotencyKey("solicitud-42");
        verify(entregaRepository, never()).saveAll(any(Iterable.class));
    }

    @Test
    void cadaPlanificacionReservaComoMaximoCienEntregasYPropagaSuIdAlCallback() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        CamionRepository camiones = mock(CamionRepository.class);
        MongoTemplate mongo = mock(MongoTemplate.class);
        WebClient.Builder builder = mock(WebClient.Builder.class);
        WebClient client = mock(WebClient.class);
        WebClient.RequestBodyUriSpec post = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec body = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec<?> headers = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec response = mock(WebClient.ResponseSpec.class);
        AtomicReference<Object> solicitudRecibida = new AtomicReference<>();
        when(builder.build()).thenReturn(client);
        when(client.post()).thenReturn(post);
        when(post.uri(anyString())).thenReturn(body);
        when(body.bodyValue(any())).thenAnswer(invocation -> {
            solicitudRecibida.set(invocation.getArgument(0));
            return headers;
        });
        when(headers.retrieve()).thenReturn(response);
        when(response.toBodilessEntity()).thenReturn(Mono.just(ResponseEntity.accepted().<Void>build()));
        when(camiones.findByRutaActivaIsNullAndActivoTrue())
                .thenReturn(List.of(new Camion("AB123CD", 10f, 3f, 100f)));

        AtomicInteger reservas = new AtomicInteger();
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(Entrega.class)))
                .thenAnswer(invocation -> {
                    int indice = reservas.getAndIncrement();
                    if (indice == 100) {
                        return null;
                    }
                    Entrega entrega = new Entrega("donacion-" + indice, "Calle " + indice);
                    entrega.setId("entrega-" + indice);
                    entrega.reservarParaPlanificacion("batch", LocalDateTime.now());
                    return entrega;
                });

        LogisticaService servicio = new LogisticaService(entregas, camiones, mongo, builder);
        ReflectionTestUtils.setField(servicio, "optimizadorUrl", "https://optimizador.test/planificar");
        ReflectionTestUtils.setField(servicio, "urlCallback", "https://logistica.test/api/logistica/rutas");

        servicio.planificarRutasDelDia();

        SolicitudOptimizadorDTO solicitud = (SolicitudOptimizadorDTO) solicitudRecibida.get();
        assertThat(solicitud.getEntregas()).hasSize(100);
        assertThat(solicitud.getUrlCallback()).contains("planificacionId=");
        assertThat(reservas.get()).isEqualTo(100);
    }

    @Test
    void callbackVacioLiberaElLoteParaReintento() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        Entrega reservada = new Entrega("donacion-1", "Calle 1");
        reservada.setId("entrega-1");
        reservada.reservarParaPlanificacion("batch-1", LocalDateTime.now());
        when(entregas.findByPlanificacionIdAndEstadoPlanificacion("batch-1", EstadoPlanificacion.ENVIADA))
                .thenReturn(List.of(reservada));

        LogisticaService servicio = new LogisticaService(
                entregas, mock(CamionRepository.class), mock(MongoTemplate.class), WebClient.builder());
        assertThat(servicio.procesarCallbackPlanificador(List.of(), "batch-1")).isTrue();

        assertThat(reservada.getEstadoPlanificacion()).isEqualTo(EstadoPlanificacion.DISPONIBLE);
        assertThat(reservada.getPlanificacionId()).isNull();
        verify(entregas).saveAll(List.of(reservada));
    }

    @Test
    void errorDelOptimizadorLiberaElLoteParaReintento() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        CamionRepository camiones = mock(CamionRepository.class);
        MongoTemplate mongo = mock(MongoTemplate.class);
        WebClient.Builder builder = mock(WebClient.Builder.class);
        WebClient client = mock(WebClient.class);
        WebClient.RequestBodyUriSpec post = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec body = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec<?> headers = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec response = mock(WebClient.ResponseSpec.class);
        Entrega reservada = new Entrega("donacion-1", "Calle 1");
        reservada.setId("entrega-1");
        reservada.reservarParaPlanificacion("batch", LocalDateTime.now());
        when(builder.build()).thenReturn(client);
        when(client.post()).thenReturn(post);
        when(post.uri(anyString())).thenReturn(body);
        when(body.bodyValue(any())).thenAnswer(invocation -> headers);
        when(headers.retrieve()).thenReturn(response);
        when(response.toBodilessEntity()).thenReturn(Mono.error(new IllegalStateException("optimizador caído")));
        when(camiones.findByRutaActivaIsNullAndActivoTrue())
                .thenReturn(List.of(new Camion("AB123CD", 10f, 3f, 100f)));
        when(entregas.findByPlanificacionIdAndEstadoPlanificacion(
                anyString(), eq(EstadoPlanificacion.ENVIADA))).thenReturn(List.of(reservada));
        AtomicInteger reservas = new AtomicInteger();
        when(mongo.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(Entrega.class)))
                .thenAnswer(invocation -> reservas.getAndIncrement() == 0 ? reservada : null);

        LogisticaService servicio = new LogisticaService(entregas, camiones, mongo, builder);
        ReflectionTestUtils.setField(servicio, "optimizadorUrl", "https://optimizador.test/planificar");
        ReflectionTestUtils.setField(servicio, "urlCallback", "https://logistica.test/api/logistica/rutas");

        servicio.planificarRutasDelDia();

        assertThat(reservada.getEstadoPlanificacion()).isEqualTo(EstadoPlanificacion.DISPONIBLE);
        assertThat(reservada.getPlanificacionId()).isNull();
        verify(entregas).saveAll(List.of(reservada));
    }

    @Test
    void callbackAsignaEntregaYUnCallbackDuplicadoNoLaVuelveAProcesar() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        CamionRepository camiones = mock(CamionRepository.class);
        Entrega reservada = new Entrega("donacion-1", "Calle 1");
        reservada.setId("entrega-1");
        reservada.reservarParaPlanificacion("batch-1", LocalDateTime.now());
        Camion camion = new Camion("AB123CD", 10f, 3f, 100f);
        when(entregas.findByPlanificacionIdAndEstadoPlanificacion("batch-1", EstadoPlanificacion.ENVIADA))
                .thenAnswer(invocation -> reservada.getEstadoPlanificacion() == EstadoPlanificacion.ENVIADA
                        ? List.of(reservada) : List.of());
        when(entregas.findById("entrega-1")).thenReturn(Optional.of(reservada));
        when(camiones.findById("AB123CD")).thenReturn(Optional.of(camion));
        RutaReparto ruta = new RutaReparto("AB123CD");
        Entrega devuelta = new Entrega();
        devuelta.setId("entrega-1");
        ruta.setEntregas(List.of(devuelta));
        LogisticaService servicio = new LogisticaService(
                entregas, camiones, mock(MongoTemplate.class), WebClient.builder());

        assertThat(servicio.procesarCallbackPlanificador(List.of(ruta), "batch-1")).isTrue();
        assertThat(servicio.procesarCallbackPlanificador(List.of(ruta), "batch-1")).isFalse();

        assertThat(reservada.getEstadoPlanificacion()).isEqualTo(EstadoPlanificacion.ASIGNADA);
        // Con el camión asignado Donaciones la ve "Lista para entregar" antes de que salga.
        assertThat(reservada.getPatenteCamion()).isEqualTo("AB123CD");
        assertThat(reservada.getEstado()).isEqualTo(EstadoEntrega.PENDIENTE);
        verify(camiones).save(camion);
        verify(entregas).saveAll(List.of(reservada));
    }

    @Test
    void unCamionNuevoNaceEnElDeposito() {
        CamionRepository camiones = mock(CamionRepository.class);
        when(camiones.findById("AB123CD")).thenReturn(Optional.empty());
        when(camiones.save(any(Camion.class))).thenAnswer(invocation -> invocation.getArgument(0));
        LogisticaService servicio = new LogisticaService(
                mock(EntregaRepository.class), camiones, mock(MongoTemplate.class), WebClient.builder());

        Camion creado = servicio.crearCamion(new CamionDTO("ab-123-cd", 10f, 3f, 100f));

        assertThat(creado.getPatente()).isEqualTo("AB123CD");
        assertThat(creado.getLatitud()).isEqualTo(-34.5986);
        assertThat(creado.getLongitud()).isEqualTo(-58.4202);
        assertThat(creado.getUltimaActualizacionUbicacion()).isNotNull();
    }

    @Test
    void crearUnCamionConLaPatenteDeUnoDadoDeBajaLoReactiva() {
        CamionRepository camiones = mock(CamionRepository.class);
        Camion dadoDeBaja = new Camion("AB123CD", 5f, 2f, 50f);
        dadoDeBaja.setActivo(false);
        dadoDeBaja.ubicarEn(-34.6, -58.3, LocalDateTime.now().minusDays(3));
        when(camiones.findById("AB123CD")).thenReturn(Optional.of(dadoDeBaja));
        when(camiones.save(any(Camion.class))).thenAnswer(invocation -> invocation.getArgument(0));
        LogisticaService servicio = new LogisticaService(
                mock(EntregaRepository.class), camiones, mock(MongoTemplate.class), WebClient.builder());

        Camion reactivado = servicio.crearCamion(new CamionDTO("AB123CD", 10f, 3f, 100f));

        assertThat(reactivado.getActivo()).isTrue();
        assertThat(reactivado.getCapacidadCarga()).isEqualTo(100f);
        assertThat(reactivado.getLatitud()).isEqualTo(-34.5986);
    }

    @Test
    void crearUnCamionConLaPatenteDeUnoActivoFalla() {
        CamionRepository camiones = mock(CamionRepository.class);
        when(camiones.findById("AB123CD")).thenReturn(Optional.of(new Camion("AB123CD", 5f, 2f, 50f)));
        LogisticaService servicio = new LogisticaService(
                mock(EntregaRepository.class), camiones, mock(MongoTemplate.class), WebClient.builder());

        assertThatThrownBy(() -> servicio.crearCamion(new CamionDTO("AB123CD", 10f, 3f, 100f)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Ya existe");
    }

    @Test
    void darDeBajaUnCamionDevuelveSusEntregasPendientesAlProximoLote() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        CamionRepository camiones = mock(CamionRepository.class);
        Entrega pendiente = new Entrega("donacion-1", "Calle 1");
        pendiente.reservarParaPlanificacion("batch-1", LocalDateTime.now());
        pendiente.confirmarPlanificacion();
        pendiente.asignarCamion("AB123CD");
        RutaReparto ruta = new RutaReparto("AB123CD");
        ruta.setEntregas(List.of(pendiente));
        Camion camion = new Camion("AB123CD", 10f, 3f, 100f);
        camion.setRutaActiva(ruta);
        when(camiones.findById("AB123CD")).thenReturn(Optional.of(camion));
        LogisticaService servicio = new LogisticaService(
                entregas, camiones, mock(MongoTemplate.class), WebClient.builder());

        servicio.darDeBajaCamion("AB123CD", "avería");

        assertThat(pendiente.getEstadoPlanificacion()).isEqualTo(EstadoPlanificacion.DISPONIBLE);
        assertThat(pendiente.getPatenteCamion()).isNull();
        assertThat(camion.getActivo()).isFalse();
    }

    @Test
    void laUbicacionDelCamionSoloSeExponeMientrasLaEntregaEstaEnTraslado() {
        EntregaRepository entregas = mock(EntregaRepository.class);
        CamionRepository camiones = mock(CamionRepository.class);
        Entrega entrega = new Entrega("donacion-1", "Calle 1");
        entrega.setId("entrega-1");
        entrega.asignarCamion("AB123CD");
        Camion camion = new Camion("AB123CD", 10f, 3f, 100f);
        camion.ubicarEn(-34.6037, -58.3816, LocalDateTime.now());
        when(entregas.findById("entrega-1")).thenReturn(Optional.of(entrega));
        when(camiones.findById("AB123CD")).thenReturn(Optional.of(camion));
        LogisticaService servicio = new LogisticaService(
                entregas, camiones, mock(MongoTemplate.class), WebClient.builder());

        assertThatThrownBy(() -> servicio.camionEnTrasladoDeEntrega("entrega-1"))
                .isInstanceOf(ResponseStatusException.class);

        entrega.CambiarEstado(EstadoEntrega.EN_TRASLADO, null, null);
        assertThat(servicio.camionEnTrasladoDeEntrega("entrega-1").getLatitud()).isEqualTo(-34.6037);
    }
}
