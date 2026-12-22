package org.donatrack.integracion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.donatrack.dominio.bien.BienEstado;
import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.categoria.Categoria;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.EstadoEnTraslado;
import org.donatrack.dominio.donante.DonantePersona;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.donatrack.dominio.usuario.organizacion.Organizacion;
import org.donatrack.dominio.usuario.persona.Persona;
import org.donatrack.integracion.broker.BrokerLogistica;
import org.donatrack.integracion.dto.EntregaResponse;
import org.donatrack.integracion.dto.RegistrarDonacionRequest;
import org.donatrack.repository.DonacionesRepository;
import org.donatrack.service.NecesidadesService;
import org.donatrack.integracion.IncentivosClient;
import org.donatrack.integracion.NotificacionesClient;
import org.donatrack.integracion.DestinatarioResolver;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Una donación puede tener varias entregas en Logística (replanificación tras una entrega no
 * recibida, o filas duplicadas por un callback sin id). El polling debe quedarse con una sola
 * por donación, porque comparar todas contra el único estado local de la donación lo hace
 * notificar en loop en cada ciclo.
 */
class LogisticaPollingSchedulerTest {

    private final LogisticaPollingScheduler scheduler =
            new LogisticaPollingScheduler(null, null, null, null, null, null, null);

    @Test
    void registraEnIncentivosLaOrganizacionAlConfirmarseLaEntrega() {
        DonacionesRepository donaciones = mock(DonacionesRepository.class);
        IncentivosClient incentivos = mock(IncentivosClient.class);
        NecesidadesService necesidades = mock(NecesidadesService.class);
        Donacion donacion = donacionEnTraslado();
        when(donaciones.findById(42L)).thenReturn(Optional.of(donacion));
        LogisticaPollingScheduler procesador = new LogisticaPollingScheduler(
                mock(BrokerLogistica.class),
                donaciones,
                mock(NotificacionesClient.class),
                incentivos,
                new DestinatarioResolver(),
                mock(TransactionTemplate.class),
                necesidades);
        EntregaResponse entrega = entrega("1", "42", "ENTREGADA");

        procesador.procesarEntrega(entrega);

        ArgumentCaptor<RegistrarDonacionRequest> request = ArgumentCaptor.forClass(RegistrarDonacionRequest.class);
        verify(incentivos).registrarDonacion(eq("7"), request.capture());
        assertThat(request.getValue().getNombreUsuario()).isEqualTo("Ana Perez");
        assertThat(request.getValue().getOrganizacion()).isEqualTo("Comedor Norte");
        assertThat(request.getValue().getDonacionId()).isEqualTo(42L);
        assertThat(request.getValue().getCantidadUnidades()).isEqualTo(2);
        verify(necesidades).registrarEntregaConfirmada(eq(9L), eq(12L), eq(2), any(LocalDate.class));
    }

    @Test
    void seQuedaConLaEntregaMasRecienteDeCadaDonacion() {
        List<EntregaResponse> seleccionadas = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("1", "1", "ENTREGADA"),
                entrega("5", "1", "EN_TRASLADO"),
                entrega("9", "1", "PENDIENTE")));

        assertThat(seleccionadas).hasSize(1);
        assertThat(seleccionadas.get(0).getId()).isEqualTo("9");
    }

    @Test
    void noPierdeEntregasDeDonacionesDistintas() {
        List<EntregaResponse> seleccionadas = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("1", "1", "EN_TRASLADO"),
                entrega("2", "2", "ENTREGADA"),
                entrega("3", "3", "PENDIENTE")));

        assertThat(seleccionadas)
                .extracting(EntregaResponse::getDonacionId)
                .containsExactly("1", "2", "3");
    }

    @Test
    void elOrdenDeLlegadaNoAlteraElResultado() {
        List<EntregaResponse> ascendente = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("4", "7", "EN_TRASLADO"),
                entrega("8", "7", "ENTREGADA")));
        List<EntregaResponse> descendente = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("8", "7", "ENTREGADA"),
                entrega("4", "7", "EN_TRASLADO")));

        assertThat(ascendente.get(0).getId()).isEqualTo("8");
        assertThat(descendente.get(0).getId()).isEqualTo("8");
    }

    @Test
    void conObjectIdsDeMongoUsaLaFechaDeCreacion() {
        EntregaResponse vieja = entrega("6720f0a1c3b2a10001000002", "3", "NO_RECIBIDA");
        vieja.setFechaCreacion(LocalDateTime.of(2026, 10, 1, 10, 0));
        EntregaResponse nueva = entrega("6720f0a1c3b2a10001000001", "3", "PENDIENTE");
        nueva.setFechaCreacion(LocalDateTime.of(2026, 10, 2, 10, 0));

        List<EntregaResponse> seleccionadas = scheduler.ultimaEntregaPorDonacion(List.of(vieja, nueva));

        assertThat(seleccionadas.get(0).getId()).isEqualTo("6720f0a1c3b2a10001000001");
    }

    @Test
    void sinFechaComparaLosObjectIds() {
        List<EntregaResponse> seleccionadas = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("6720f0a1c3b2a10001000009", "3", "EN_TRASLADO"),
                entrega("6720f0a1c3b2a1000100000a", "3", "PENDIENTE")));

        assertThat(seleccionadas.get(0).getId()).isEqualTo("6720f0a1c3b2a1000100000a");
    }

    @Test
    void ignoraEntregasSinDonacionAsociada() {
        List<EntregaResponse> seleccionadas = scheduler.ultimaEntregaPorDonacion(List.of(
                entrega("1", null, "ENTREGADA"),
                entrega("2", "4", "EN_TRASLADO")));

        assertThat(seleccionadas)
                .extracting(EntregaResponse::getDonacionId)
                .containsExactly("4");
    }

    @Test
    void toleraLaListaVacia() {
        assertThat(scheduler.ultimaEntregaPorDonacion(List.of())).isEmpty();
    }

    private EntregaResponse entrega(String id, String donacionId, String estado) {
        EntregaResponse entrega = new EntregaResponse();
        entrega.setId(id);
        entrega.setDonacionId(donacionId);
        entrega.setEstado(estado);
        return entrega;
    }

    private Donacion donacionEnTraslado() {
        Categoria categoria = new Categoria("Alimentos");
        Subcategoria subcategoria = new Subcategoria("Secos", categoria);
        subcategoria.setId(12L);
        BienEstado bien = new BienEstado("Arroz", "Arroz", subcategoria, true);
        Persona persona = new Persona("Ana", "Perez", 30, "12345678", "F", "Calle 1",
                new Contacto("MAIL", "ana@example.com"));
        DonantePersona donante = new DonantePersona(persona);
        donante.setId(7L);
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(
                TipoEntidadBeneficiaria.COMEDOR, "Calle 2", new Organizacion("Comedor Norte", "30-12345678-9"));
        entidad.setId(9L);
        Donacion donacion = new Donacion(donante, new ItemBien(bien, 2), subcategoria);
        donacion.setId(42L);
        donacion.setEntidadAEntregar(entidad);
        donacion.setEstadoDonacion(new EstadoEnTraslado());
        return donacion;
    }
}
