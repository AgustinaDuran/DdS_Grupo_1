package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.donatrack.controller.dto.Donantes.ContactoDTO;
import org.donatrack.controller.dto.Donantes.CrearDonanteDTO;
import org.donatrack.controller.dto.Donantes.TipoDonante;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.integracion.DestinatarioResolver;
import org.donatrack.integracion.KeycloakUserClient;
import org.donatrack.integracion.NotificacionesClient;
import org.donatrack.integracion.dto.NotificacionRequest;
import org.donatrack.repository.DonantesRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** El mail de alta tiene que llevar el usuario y la contraseña temporal con la que se creó la cuenta. */
class DonantesBienvenidaTest {

    private DonantesService servicio;
    private KeycloakUserClient keycloak;
    private NotificacionesClient notificaciones;

    @BeforeEach
    void preparar() {
        preparar(true);
    }

    private void preparar(boolean enviarMailsImportacion) {
        DonantesRepository repositorio = mock(DonantesRepository.class);
        when(repositorio.save(any(Donante.class))).thenAnswer(invocacion -> invocacion.getArgument(0));
        when(repositorio.findAll()).thenReturn(List.of());
        keycloak = mock(KeycloakUserClient.class);
        when(keycloak.crearDonante(anyString(), any(), any(), anyString())).thenReturn("kc-1");
        notificaciones = mock(NotificacionesClient.class);
        servicio = new DonantesService(repositorio, mock(UsuariosService.class), null,
                keycloak, notificaciones, new DestinatarioResolver(), "http://localhost:3000",
                enviarMailsImportacion);
    }

    private static CrearDonanteDTO alta(String contrasenaTemporal) {
        CrearDonanteDTO dto = new CrearDonanteDTO();
        dto.setTipo(TipoDonante.JURIDICA);
        dto.setRazonSocial("Arcos Plateados");
        dto.setCuit("30-71234567-8");
        dto.setRubro("Gastronomía");
        dto.setContactoDTOPredeterminado(new ContactoDTO("MAIL", "ana@mail.com"));
        dto.setContrasenaTemporal(contrasenaTemporal);
        return dto;
    }

    private String mensajeEnviado() {
        ArgumentCaptor<NotificacionRequest> captor = ArgumentCaptor.forClass(NotificacionRequest.class);
        verify(notificaciones).enviar(captor.capture());
        return captor.getValue().getMensaje();
    }

    @Test
    void conLaContrasenaQueGeneroElFrontElMailLlevaUsuarioYContrasena() {
        servicio.registrarDonante(alta("Temporal#2026"));

        verify(keycloak).crearDonante(eq("ana@mail.com"), any(), any(), eq("Temporal#2026"));
        assertThat(mensajeEnviado())
                .contains("Usuario: ana@mail.com")
                .contains("Contraseña temporal: Temporal#2026")
                .contains("http://localhost:3000/login");
    }

    @Test
    void sinContrasenaSeGeneraUnaYEsLaMismaQueViajaEnElMail() {
        servicio.registrarDonante(alta(null));

        ArgumentCaptor<String> contrasena = ArgumentCaptor.forClass(String.class);
        verify(keycloak).crearDonante(eq("ana@mail.com"), any(), any(), contrasena.capture());
        assertThat(mensajeEnviado())
                .contains("Usuario: ana@mail.com")
                .contains("Contraseña temporal: " + contrasena.getValue());
    }

    @Test
    void elDonanteImportadoRecibeElMailSiLaOpcionEstaActiva() {
        servicio.registrarDonanteImportado(alta(null));

        assertThat(mensajeEnviado()).contains("Usuario: ana@mail.com");
    }

    @Test
    void conLaOpcionApagadaLaImportacionCreaLaCuentaPeroNoMandaMail() {
        preparar(false);

        servicio.registrarDonanteImportado(alta(null));

        verify(keycloak).crearDonante(eq("ana@mail.com"), any(), any(), anyString());
        verify(notificaciones, never()).enviar(any());
    }

    @Test
    void laOpcionApagadaNoAfectaAlAltaIndividual() {
        preparar(false);

        servicio.registrarDonante(alta(null));

        assertThat(mensajeEnviado()).contains("Usuario: ana@mail.com");
    }
}
