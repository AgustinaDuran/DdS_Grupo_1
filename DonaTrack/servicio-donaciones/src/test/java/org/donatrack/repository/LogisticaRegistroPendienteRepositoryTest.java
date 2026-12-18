package org.donatrack.repository;

import org.donatrack.integracion.broker.LogisticaRegistroPendiente;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class LogisticaRegistroPendienteRepositoryTest {

    @Autowired
    private LogisticaRegistroPendienteRepository repository;

    @Test
    void buscaSoloLosRegistrosCuyoReintentoYaVencio() {
        LocalDateTime ahora = LocalDateTime.now();
        LogisticaRegistroPendiente vencido =
                repository.save(new LogisticaRegistroPendiente("{}", ahora.minusMinutes(2)));
        repository.save(new LogisticaRegistroPendiente("{}", ahora.plusMinutes(2)));

        assertThat(repository.findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(ahora))
                .containsExactly(vencido);
    }
}
