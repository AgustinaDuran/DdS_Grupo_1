package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.donatrack.model.Notificacion;
import org.donatrack.repository.NotificacionesRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;

@DataJpaTest
class NotificadorHistorialTest {

    @Autowired
    private NotificacionesRepository repositorio;

    private Notificador notificador;
    private List<Notificacion> guardadas;

    @BeforeEach
    void setUp() {
        notificador = new Notificador(repositorio, mock(MedioEnvioFactory.class), new SimpleMeterRegistry());
        guardadas = java.util.stream.IntStream.rangeClosed(1, 25)
                .mapToObj(i -> repositorio.save(new Notificacion("donante" + i + "@mail.com", "Donante " + i, "Mensaje " + i, null)))
                .toList();
    }

    @Test
    void devuelveLaPaginaPedidaConLasMasRecientesPrimero() {
        Page<Notificacion> primera = notificador.obtenerNotificaciones(0, 10);
        Page<Notificacion> segunda = notificador.obtenerNotificaciones(1, 10);
        Page<Notificacion> ultima = notificador.obtenerNotificaciones(2, 10);

        assertThat(primera.getContent()).hasSize(10);
        assertThat(segunda.getContent()).hasSize(10);
        assertThat(ultima.getContent()).hasSize(5);
        assertThat(primera.getTotalElements()).isEqualTo(25);
        assertThat(primera.getTotalPages()).isEqualTo(3);

        // La última guardada va primero, la primera guardada va al final.
        assertThat(primera.getContent().getFirst().getId()).isEqualTo(guardadas.getLast().getId());
        assertThat(ultima.getContent().getLast().getId()).isEqualTo(guardadas.getFirst().getId());
        assertThat(primera.getContent()).extracting(Notificacion::getFechaEnvio)
                .isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    void acotaElTamanioYLaPagina() {
        assertThat(notificador.obtenerNotificaciones(0, 500).getSize()).isEqualTo(Notificador.TAMANIO_MAXIMO);
        assertThat(notificador.obtenerNotificaciones(0, 0).getSize()).isEqualTo(1);
        assertThat(notificador.obtenerNotificaciones(-3, 10).getNumber()).isZero();
    }
}
