package org.donatrack.repository;

import org.donatrack.model.Notificacion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// El historial se pide paginado con findAll(Pageable), que ya trae JpaRepository.
@Repository
public interface NotificacionesRepository extends JpaRepository<Notificacion, Long> {
}
