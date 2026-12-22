package org.donatrack.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.donatrack.controller.dto.EstadisticasPublicasDTO;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.repository.DonacionesRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Últimos 30 días en números" de la landing:
 * - donaciones realizadas: las que ingresaron al depósito en el período;
 * - entidades beneficiadas: entidades distintas que recibieron una donación (pasó a ENTREGADA) en el período.
 */
@Service
public class EstadisticasPublicasService {

    public static final int DIAS = 30;

    private final DonacionesRepository donacionesRepository;
    private final Clock clock;

    @Autowired
    public EstadisticasPublicasService(DonacionesRepository donacionesRepository) {
        this(donacionesRepository, Clock.systemDefaultZone());
    }

    EstadisticasPublicasService(DonacionesRepository donacionesRepository, Clock clock) {
        this.donacionesRepository = donacionesRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public EstadisticasPublicasDTO obtener() {
        LocalDateTime desde = LocalDateTime.now(clock).minusDays(DIAS);
        return new EstadisticasPublicasDTO(
                DIAS,
                donacionesRepository.countByFechaIngresoGreaterThanEqual(desde),
                donacionesRepository.contarEntidadesConEstadoDesde(TipoEstado.ENTREGADA, desde));
    }
}
