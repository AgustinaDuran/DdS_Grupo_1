package org.donatrack.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class LogisticaExceptionHandlerTest {

    @Test
    void recursoInexistenteConservaElEstado404() {
        LogisticaExceptionHandler handler = new LogisticaExceptionHandler();

        var response = handler.manejarErrorHttp(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Entrega no encontrada"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsEntry("status", 404)
                .containsEntry("message", "Entrega no encontrada");
    }
}
