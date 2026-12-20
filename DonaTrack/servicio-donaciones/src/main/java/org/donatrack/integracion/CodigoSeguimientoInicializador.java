package org.donatrack.integracion;

import java.util.List;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.repository.DonacionesRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Al arrancar, asigna código de seguimiento a las donaciones registradas antes de que existiera
 * la columna. Las nuevas lo reciben en Donacion.asignarCodigoSeguimiento (@PrePersist).
 */
@Component
public class CodigoSeguimientoInicializador implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CodigoSeguimientoInicializador.class);

    private final DonacionesRepository donacionesRepository;

    public CodigoSeguimientoInicializador(DonacionesRepository donacionesRepository) {
        this.donacionesRepository = donacionesRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<Donacion> sinCodigo = donacionesRepository.findByCodigoSeguimientoIsNull();
        if (sinCodigo.isEmpty()) {
            return;
        }
        sinCodigo.forEach(Donacion::asignarCodigoSeguimiento);
        donacionesRepository.saveAll(sinCodigo);
        log.info("Código de seguimiento asignado a {} donaciones existentes", sinCodigo.size());
    }
}
