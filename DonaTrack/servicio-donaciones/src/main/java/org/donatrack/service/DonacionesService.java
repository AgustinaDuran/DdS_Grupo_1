package org.donatrack.service;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.donatrack.controller.dto.Donaciones.ActualizarDonacionDTO;
import org.donatrack.controller.dto.Donaciones.CrearDonacionDTO;
import org.donatrack.controller.dto.Donaciones.FiltrosDonacionDTO;
import org.donatrack.repository.DonacionesRepository;
import org.donatrack.repository.DonacionesCompletasRepository;
import org.donatrack.dominio.donante.*;
import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.donacion.*;
import org.donatrack.dominio.entidadBeneficiaria.*;
import org.donatrack.integracion.DestinatarioResolver;
import org.donatrack.integracion.IncentivosClient;
import org.donatrack.integracion.broker.BrokerLogistica;
import org.donatrack.integracion.NotificacionesClient;
import org.donatrack.integracion.dto.DepositoRequest;
import org.donatrack.integracion.dto.EntregaRequest;
import org.donatrack.integracion.dto.RegistrarDonacionRequest;
import org.donatrack.repository.ResultadoAsignacionRepository;
import org.donatrack.dominio.algoritmo.ResultadoAsignacion;
import org.donatrack.service.excepciones.DonacionNoEncontradaException;
import org.donatrack.service.excepciones.RankingNoCalculadoException;
import org.donatrack.service.excepciones.TransicionEstadoInvalidaException;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

@Service
public class DonacionesService {
    private static final Logger log = LoggerFactory.getLogger(DonacionesService.class);
    private DonacionesRepository donacionesRepository;
    private DonacionesCompletasRepository donacionesCompletasRepository;
    private DonantesService donantesService;
    private EntidadesBeneficiariasService entidadesBeneficiariasService;
    private BienesService bienesService;
    private ResultadoAsignacionRepository resultadosRepository;

    private final NotificacionesClient notificacionesClient;
    private final IncentivosClient incentivosClient;
    private final BrokerLogistica brokerLogistica;
    private final DestinatarioResolver destinatarioResolver;
    private final MeterRegistry meterRegistry;

    public DonacionesService(DonacionesRepository donacionesRepository,
                             DonacionesCompletasRepository donacionesCompletasRepository,
                             DonantesService donantesService,
                             EntidadesBeneficiariasService entidadesBeneficiariasService, BienesService bienesService,
                             NotificacionesClient notificacionesClient, IncentivosClient incentivosClient,
                             BrokerLogistica brokerLogistica, DestinatarioResolver destinatarioResolver,
                             ResultadoAsignacionRepository resultadosRepository,
                             MeterRegistry meterRegistry) {
        this.donacionesRepository = donacionesRepository;
        this.donacionesCompletasRepository = donacionesCompletasRepository;
        this.donantesService = donantesService;
        this.entidadesBeneficiariasService = entidadesBeneficiariasService;
        this.bienesService = bienesService;
        this.notificacionesClient = notificacionesClient;
        this.incentivosClient = incentivosClient;
        this.brokerLogistica = brokerLogistica;
        this.destinatarioResolver = destinatarioResolver;
        this.resultadosRepository = resultadosRepository;
        this.meterRegistry = meterRegistry;
    }

    public List<Donacion> obtenerDonaciones(FiltrosDonacionDTO filtrosDonacionDTO) {
        List<Donacion> donaciones = donacionesRepository.buscarConFiltros(
                filtrosDonacionDTO.getTipoEstado(),
                filtrosDonacionDTO.getFechaDesde(),
                filtrosDonacionDTO.getFechaHasta(),
                filtrosDonacionDTO.getSubcategoria());

        return donaciones;
    }

    public Donacion obtenerDonacionPorId(Long id) {
        return donacionesRepository.findById(id).orElse(null);
    }

    public List<Donacion> registrarDonacion(CrearDonacionDTO nuevaDonacion) {
                if (nuevaDonacion.getDonanteId() == null) {
            throw new IllegalArgumentException("Falta indicar el donante.");
        }
        Donante donante = this.donantesService.obtenerDonantePorId(nuevaDonacion.getDonanteId())
                .orElseThrow(() -> new IllegalArgumentException("El donante indicado no existe."));
        if (nuevaDonacion.getItems() == null || nuevaDonacion.getItems().isEmpty()) {
            throw new IllegalArgumentException("La donación debe tener al menos un bien.");
        }
        List<ItemBien> itemBienes = this.bienesService.convertirItemsDTOaItemsBien(nuevaDonacion.getItems());


        DonacionCompleta donacionCompleta = new DonacionCompleta(donante, itemBienes, nuevaDonacion.getDescripcion());
        donacionesCompletasRepository.save(donacionCompleta);

        List<Donacion> donacionesSegmentadas = donacionCompleta.segmentarDonacion();
        donacionesRepository.saveAll(donacionesSegmentadas);
        log.info("Donación segmentada: donanteId={}, bienes={}, resultantes={}, ids={}", donante.getId(),
                itemBienes.size(), donacionesSegmentadas.size(), donacionesSegmentadas.stream().map(Donacion::getId).toList());
        donacionesSegmentadas.forEach(this::contarDonacionRegistrada);

        donacionesSegmentadas.forEach(d -> donante.agregarDonacionHistorica(d)); // de nuevo, puede que labure con ID's
                                                                                 // despues

        this.donantesService.guardarDonante(donante);

        // Avisar a Incentivos que el donante donó (impacta en el progreso de misiones).
        String nombreUsuario = destinatarioResolver.nombreUsuarioDe(donante);
        for (Donacion donacion : donacionesSegmentadas) {
            incentivosClient.registrarDonacion(nombreUsuario, construirRegistroIncentivos(donacion));
        }
        return donacionesSegmentadas;
    }

    public void eliminarDonacionPorId(Long id) {
        log.info("Donación {} eliminada", id);
        donacionesRepository.deleteById(id);
    }
    
    @Transactional
    public Donacion actualizarDonacion(Long id, ActualizarDonacionDTO datosActualizacion) {
        Donacion donacion = donacionesRepository.findById(id)
                .orElseThrow(() -> new DonacionNoEncontradaException("La donación no existe o fue eliminada."));

        if (datosActualizacion.getTipoEstado() != null) {
            donacion = this.cambiarEstadoDonacion(donacion, datosActualizacion);
        }
        if (datosActualizacion.getFotoEntrega() != null) {
            donacion.setFotoEntrega(datosActualizacion.getFotoEntrega());
            log.info("Donación {}: foto de entrega cargada", donacion.getId());
        }

        return donacionesRepository.save(donacion);
    }

    private Donacion cambiarEstadoDonacion(Donacion donacion, ActualizarDonacionDTO datosActualizacion) {
        TipoEstado nuevoEstado = datosActualizacion.getTipoEstado();
        // Se guarda antes del switch: después, getEstadoDonacion() ya devuelve el estado nuevo.
        TipoEstado anterior = donacion.getEstadoDonacion() != null ? donacion.getEstadoDonacion().getEstado() : null;
        if (!donacion.esEstadoValido(nuevoEstado)) {
            log.warn("Donación {}: transición inválida {} -> {}", donacion.getId(), anterior, nuevoEstado);
            throw new TransicionEstadoInvalidaException("Otra persona ya actualizó esta donación.");
        }

        switch (nuevoEstado) {
            case EN_DEPOSITO:
                donacion.siguiente();
                break;
            case ASIGNACION_REALIZADA:
                if (datosActualizacion.getEntidadId() == null) {
                    throw new IllegalArgumentException("Falta elegir la entidad.");
                }
                EntidadBeneficiaria entidad = entidadesBeneficiariasService.obtenerEntidadPorId(datosActualizacion.getEntidadId());
                if(entidad==null) {
                    throw new IllegalArgumentException("La entidad elegida no existe.");
                }
                ResultadoAsignacion resultado = resultadosRepository.findByDonacionId(donacion.getId())
                .orElseThrow(() -> new RankingNoCalculadoException("Esta donación todavía no tiene ranking."));

                resultado.confirmarDestinoFinal(entidad);
                log.info("Donación {}: destino final confirmado -> entidad {}", donacion.getId(), entidad.getId());
                resultadosRepository.delete(resultado);
                notificarAsignacion(donacion, entidad);
                enviarEntregaALogistica(donacion, entidad);
                break;
            case LISTA_PARA_ENTREGAR:
                donacion.siguiente();
                break;
            case EN_TRASLADO:
                // Los eventos de traslado/entrega los origina Logística y se detectan por
                // polling (LogisticaPollingScheduler); allí se disparan las notificaciones.
                donacion.siguiente();
                break;
            case ENTREGADA:
                donacion.siguiente();
                break;
            case ENTREGA_FALLIDA:
                donacion.falloEnEstado(datosActualizacion.getJustificacionEntregaFallida());
                log.info("Donación {}: entrega fallida, justificación='{}'",
                        donacion.getId(), datosActualizacion.getJustificacionEntregaFallida());
                break;
            case VENCIDA:
                donacion.falloEnEstado();
                resultadosRepository.deleteByDonacionId(donacion.getId());
                break;
            default:
                throw new IllegalArgumentException("Tipo de estado no válido");

        }

        // Sólo llega acá si la transición fue válida (las inválidas lanzan excepción antes).
        meterRegistry.counter("donatrack.donaciones.transiciones", "estado", nuevoEstado.name()).increment();

        // Trazabilidad y auditoría de estados (Entrega 2). El dashboard de logs filtra por este formato.
        log.info("Donación {}: {} -> {}", donacion.getId(), anterior, donacion.getEstadoDonacion().getEstado());

        return donacion;
    }

    private void notificarAsignacion(Donacion donacion, EntidadBeneficiaria entidad) {
        String descripcion = descripcionDonacion(donacion);
        notificacionesClient.enviar(destinatarioResolver.paraEntidad(entidad,
                "Se te asignó una donación (" + descripcion + ") en base a tus necesidades."));
        notificacionesClient.enviar(destinatarioResolver.paraDonante(donacion.getDonante(),
                "Tu donación (" + descripcion + ") fue asignada a una entidad beneficiaria."));
    }

    private void enviarEntregaALogistica(Donacion donacion, EntidadBeneficiaria entidad) {
        // Donaciones deja disponible la info de la entrega; Logística nunca llama a donaciones.
        EntregaRequest entrega = new EntregaRequest(String.valueOf(donacion.getId()), entidad.getDireccion());
        brokerLogistica.registrarEntregas(new DepositoRequest(List.of(entrega)));
    }

    private RegistrarDonacionRequest construirRegistroIncentivos(Donacion donacion) {
        String subcategoria = donacion.getSubcategoria() != null ? donacion.getSubcategoria().getNombre() : null;
        List<String> bienes = donacion.getItemBienes().stream()
                .map(item -> item.getBien().getNombre())
                .toList();
        return new RegistrarDonacionRequest(
                subcategoria,
                bienes,
                null,
                donacion.getFechaIngreso() != null ? donacion.getFechaIngreso().toLocalDate() : null,
                destinatarioResolver.paraDonante(donacion.getDonante(), "").getContactos());
    }

    // Tag "categoria": las categorías las carga un administrador y son pocas, así que la cantidad
    // de series en Prometheus queda acotada. Nunca usar como tag ids, donantes ni descripciones.
    private void contarDonacionRegistrada(Donacion donacion) {
        String categoria = donacion.getSubcategoria() != null && donacion.getSubcategoria().getCategoria() != null
                ? donacion.getSubcategoria().getCategoria().getNombre()
                : "sin_categoria";
        meterRegistry.counter("donatrack.donaciones.registradas", "categoria", categoria).increment();
    }

    private String descripcionDonacion(Donacion donacion) {
        if (donacion.getSubcategoria() != null) {
            return donacion.getSubcategoria().getNombre();
        }
        return donacion.getDescripcion() != null ? donacion.getDescripcion() : "donación";
    }

}
