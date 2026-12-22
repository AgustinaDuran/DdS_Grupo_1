package org.donatrack.repository;

import org.donatrack.integracion.broker.LogisticaRegistroPendiente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface LogisticaRegistroPendienteRepository extends JpaRepository<LogisticaRegistroPendiente, Long> {

    List<LogisticaRegistroPendiente> findTop5ByProximoIntentoLessThanEqualOrderByProximoIntentoAsc(
            LocalDateTime ahora);
}
