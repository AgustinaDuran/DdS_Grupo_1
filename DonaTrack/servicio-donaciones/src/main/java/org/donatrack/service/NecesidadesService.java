package org.donatrack.service;

import java.time.LocalDate;
import java.util.List;

import org.donatrack.controller.dto.Necesidad.ActualizarNecesidadDTO;
import org.donatrack.service.excepciones.NecesidadNoEncontradaException;
import org.donatrack.service.excepciones.NecesidadSatisfechaException;
import org.donatrack.controller.dto.Necesidad.CrearNecesidadDTO;
import org.donatrack.controller.dto.Necesidad.FiltrosNecesidadDTO;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.necesidades.Necesidad;
import org.donatrack.dominio.necesidades.NecesidadExtraordinaria;
import org.donatrack.dominio.necesidades.NecesidadRecurrente;
import org.donatrack.dominio.necesidades.Periodo;
import org.donatrack.dominio.necesidades.TipoNecesidad;
import org.donatrack.repository.NecesidadesRepository;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NecesidadesService {

    private final NecesidadesRepository necesidadesRepository;
    private final EntidadesBeneficiariasService entidadesBeneficiariasService;
    private final CategoriasService categoriasService;

    public NecesidadesService(NecesidadesRepository necesidadesRepository,
                              EntidadesBeneficiariasService entidadesBeneficiariasService,
                              CategoriasService categoriasService) {
        this.necesidadesRepository = necesidadesRepository;
        this.entidadesBeneficiariasService = entidadesBeneficiariasService;
        this.categoriasService = categoriasService;
    }

    public List<Necesidad> obtenerNecesidades(FiltrosNecesidadDTO filtrosNecesidadDTO) {
        evaluarPeriodos(LocalDate.now());
        return necesidadesRepository.buscarConFiltros(
                filtrosNecesidadDTO.getEntidadId(),
                filtrosNecesidadDTO.getSubcategoriaId(),
                filtrosNecesidadDTO.getTipo(),
                filtrosNecesidadDTO.getActiva());
    }

    public Necesidad obtenerNecesidadPorId(Long id) {
        return necesidadesRepository.findById(id).orElse(null);
    }

    public Necesidad registrarNecesidad(CrearNecesidadDTO nuevaNecesidad) {
        EntidadBeneficiaria entidad = null;
        if (nuevaNecesidad.getEntidadId() != null) {
            entidad = entidadesBeneficiariasService.obtenerEntidadPorId(nuevaNecesidad.getEntidadId());
        }
        Subcategoria subcategoria = null;
        if (nuevaNecesidad.getSubcategoriaId() != null) {
            subcategoria = categoriasService.obtenerSubcategoriaPorId(nuevaNecesidad.getSubcategoriaId());
        }

        Necesidad necesidad;
        if (nuevaNecesidad.getTipo() == TipoNecesidad.RECURRENTE) {
            Periodo periodo = new Periodo(nuevaNecesidad.getTipoPeriodo(), nuevaNecesidad.getFrecuencia());
            necesidad = new NecesidadRecurrente(entidad, subcategoria, nuevaNecesidad.getDescripcion(),
                    nuevaNecesidad.getCantidad(), true, periodo);
        } else {
            necesidad = new NecesidadExtraordinaria(entidad, subcategoria, nuevaNecesidad.getDescripcion(),
                    nuevaNecesidad.getCantidad(), true, nuevaNecesidad.getMotivo());
        }

        necesidadesRepository.save(necesidad);
        if (entidad != null) {
            entidad.registrarNecesidad(necesidad);
        }
        return necesidad;
    }

    public Necesidad actualizarNecesidad(Long id, ActualizarNecesidadDTO datosActualizacion) {
        Necesidad necesidad = necesidadesRepository.findById(id).orElse(null);
        if (necesidad == null) {
            throw new IllegalArgumentException("No se encontró la necesidad con el ID proporcionado");
        }
        if (datosActualizacion.getDescripcion() != null) {
            necesidad.setDescripcion(datosActualizacion.getDescripcion());
        }
        if (datosActualizacion.getCantidad() != null) {
            necesidad.setCantidad(datosActualizacion.getCantidad());
        }
        if (datosActualizacion.getActiva() != null) {
            necesidad.setActiva(datosActualizacion.getActiva());
        }
        if (necesidad instanceof NecesidadRecurrente recurrente && datosActualizacion.getTipoPeriodo() != null) {
            recurrente.setPeriodoTiempo(new Periodo(datosActualizacion.getTipoPeriodo(), datosActualizacion.getFrecuencia()));
        }
        if (necesidad instanceof NecesidadExtraordinaria extraordinaria && datosActualizacion.getMotivo() != null) {
            extraordinaria.setMotivo(datosActualizacion.getMotivo());
        }

        necesidadesRepository.save(necesidad);
        return necesidad;
    }

    @Transactional
    public void registrarEntregaConfirmada(Long entidadId, Long subcategoriaId,
                                          int cantidadEntregada, LocalDate fechaEntrega) {
        if (entidadId == null || subcategoriaId == null || cantidadEntregada <= 0) {
            return;
        }

        List<Necesidad> necesidades = necesidadesRepository
                .buscarPorEntidadYSubcategoria(entidadId, subcategoriaId);
        int restante = cantidadEntregada;
        for (Necesidad necesidad : necesidades) {
            if (necesidad instanceof NecesidadRecurrente recurrente) {
                recurrente.evaluarPeriodo(fechaEntrega);
            }
            restante = necesidad.registrarEntrega(restante, fechaEntrega);
            if (restante == 0) {
                break;
            }
        }
        necesidadesRepository.saveAll(necesidades);
    }

    @Scheduled(cron = "0 0 0 * * ?")
    @Transactional
    public void evaluarPeriodos() {
        evaluarPeriodos(LocalDate.now());
    }

    private void evaluarPeriodos(LocalDate fechaActual) {
        List<NecesidadRecurrente> vencidas = necesidadesRepository.buscarRecurrentesParaReactivar(fechaActual);
        vencidas.forEach(necesidad -> necesidad.evaluarPeriodo(fechaActual));
        necesidadesRepository.saveAll(vencidas);
    }

    // Solo se dan de baja las necesidades que todavía no se satisficieron: las saldadas quedan como
    // registro de lo que la entidad recibió (y las recurrentes se reactivan solas en su próximo período).
    @Transactional
    public void eliminarNecesidadPorId(Long id) {
        Necesidad necesidad = necesidadesRepository.findById(id)
                .orElseThrow(() -> new NecesidadNoEncontradaException("La necesidad no existe o ya se dio de baja."));
        if (!Boolean.TRUE.equals(necesidad.isActiva())) {
            throw new NecesidadSatisfechaException(
                    "Solo se pueden dar de baja necesidades que todavía no se satisficieron.");
        }
        if (necesidad.getEntidad() != null && necesidad.getEntidad().getNecesidades() != null) {
            necesidad.getEntidad().getNecesidades().remove(necesidad);
        }
        necesidadesRepository.delete(necesidad);
    }
}
