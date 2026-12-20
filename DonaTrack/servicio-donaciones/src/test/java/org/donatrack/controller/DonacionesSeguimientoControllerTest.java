package org.donatrack.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.service.DonacionesService;
import org.donatrack.service.excepciones.DonacionNoEncontradaException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DonacionesSeguimientoControllerTest {

    @Test
    void codigoInexistenteDevuelveDonacionNoEncontrada() {
        DonacionesService service = mock(DonacionesService.class);
        when(service.obtenerDonacionPorCodigoSeguimiento("XXXXXXXXXX")).thenReturn(null);

        DonacionesController controller = new DonacionesController(service);

        assertThatThrownBy(() -> controller.obtenerSeguimiento("XXXXXXXXXX"))
                .isInstanceOf(DonacionNoEncontradaException.class)
                .hasMessageContaining("código de seguimiento");
    }

    @Test
    void codigoExistenteDevuelveElSeguimientoSinDatosDelDonante() {
        DonacionesService service = mock(DonacionesService.class);
        Donacion donacion = new Donacion(null, new ArrayList<>());
        donacion.setId(12L);
        donacion.asignarCodigoSeguimiento();
        when(service.obtenerDonacionPorCodigoSeguimiento(donacion.getCodigoSeguimiento())).thenReturn(donacion);

        var respuesta = new DonacionesController(service).obtenerSeguimiento(donacion.getCodigoSeguimiento());

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(respuesta.getBody().getId()).isEqualTo(12L);
        assertThat(respuesta.getBody().getCodigoSeguimiento()).isEqualTo(donacion.getCodigoSeguimiento());
    }
}
