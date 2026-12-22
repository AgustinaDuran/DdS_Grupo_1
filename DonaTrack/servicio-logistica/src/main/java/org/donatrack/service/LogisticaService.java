package org.donatrack.service;
import org.donatrack.controller.dto.EntregaEntranteDTO;
import org.donatrack.controller.dto.CamionDTO;
import org.donatrack.controller.dto.SolicitudOptimizadorDTO;
import org.donatrack.model.*;
import org.donatrack.repository.CamionRepository;
import org.donatrack.repository.EntregaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.springframework.data.domain.Sort.Direction.ASC;
import static org.springframework.data.domain.Sort.by;

@Service   // MONGO: sin @Transactional (cada save en Mongo es atómico por documento)
public class LogisticaService {

    private static final Logger log = LoggerFactory.getLogger(LogisticaService.class);

    private final EntregaRepository entregaRepository;
    private final CamionRepository camionRepository;
    private final MongoTemplate mongoTemplate;
    private final WebClient webClient;

    @Value("${optimizador.api.url:https://api.optimizador-externo.com/v1/planificar}")
    private String optimizadorUrl;

    @Value("${logistica.callback.url:https://tuservicio.donatrack.org/api/logistica/rutas}")
    private String urlCallback;

    @Value("${logistica.planificacion.timeout-ms:1800000}")
    private long timeoutPlanificacionMs;

    // Depósito de DonaTrack (por defecto, la sede Medrano de la UTN): ahí nacen los camiones.
    @Value("${logistica.deposito.latitud:-34.5986}")
    private Double depositoLatitud = -34.5986;

    @Value("${logistica.deposito.longitud:-58.4202}")
    private Double depositoLongitud = -58.4202;

    private static final int MAX_ENTREGAS_POR_LOTE = 100;

    public LogisticaService(EntregaRepository entregaRepository, CamionRepository camionRepository,
                            MongoTemplate mongoTemplate, WebClient.Builder webClientBuilder) {
        this.entregaRepository = entregaRepository;
        this.camionRepository = camionRepository;
        this.mongoTemplate = mongoTemplate;
        this.webClient = webClientBuilder.build();
    }

    @Scheduled(cron = "0 0 0 * * ?")
    public void planificarRutasProgramado() {
        planificarRutasDelDia();
    }

    @Scheduled(fixedDelayString = "${logistica.planificacion.limpieza-intervalo-ms:60000}")
    public void liberarPlanificacionesVencidasProgramado() {
        LocalDateTime vencimiento = LocalDateTime.now().minus(timeoutPlanificacionMs, ChronoUnit.MILLIS);
        Query query = Query.query(Criteria.where("estadoPlanificacion").is(EstadoPlanificacion.ENVIADA)
                .and("fechaPlanificacion").lte(vencimiento));
        Update update = new Update()
                .set("estadoPlanificacion", EstadoPlanificacion.DISPONIBLE)
                .unset("planificacionId")
                .unset("fechaPlanificacion");
        long liberadas = mongoTemplate.updateMulti(query, update, Entrega.class).getModifiedCount();
        if (liberadas > 0) {
            log.warn("Planificación: {} entregas liberadas por vencimiento del callback", liberadas);
        }
    }

    public void registrarNuevasEntregas(List<EntregaEntranteDTO> entregas) {
        List<Entrega> nuevas = entregas.stream()
                .filter(dto -> dto.getIdempotencyKey() == null || dto.getIdempotencyKey().isBlank()
                        || !entregaRepository.existsByIdempotencyKey(dto.getIdempotencyKey()))
                .map(dto -> new Entrega(dto.getDonacionId(), dto.getDireccionDestino(), dto.getIdempotencyKey()))
                .toList();
        if (!nuevas.isEmpty()) {
            entregaRepository.saveAll(nuevas);
            log.info("Recibidas {} entregas nuevas desde Donaciones: donaciones={}", nuevas.size(),
                    nuevas.stream().map(Entrega::getDonacionId).toList());
        } else {
            log.info("Reintento idempotente recibido: no hay entregas nuevas para registrar");
        }
    }

    public String planificarRutasDelDia() {
        // Los camiones dados de baja quedan sin ruta: sin filtrar por activo, se volverían a planificar.
        List<Camion> camionesDisponibles = camionRepository.findByRutaActivaIsNullAndActivoTrue();

        if (camionesDisponibles.isEmpty()) {
            log.warn("Planificación omitida: no hay camiones disponibles");
            return "No hay camiones disponibles para planificar.";
        }

        String planificacionId = UUID.randomUUID().toString();
        List<Entrega> lote = reservarLote(planificacionId);
        if (lote.isEmpty()) {
            log.info("Planificación omitida: no hay entregas pendientes disponibles");
            return "No hay entregas pendientes para planificar.";
        }

        SolicitudOptimizadorDTO solicitud = new SolicitudOptimizadorDTO(
                camionesDisponibles, lote, urlCallback, planificacionId);
        log.info("Planificación {}: camiones={}, lote={}",
                planificacionId, camionesDisponibles.size(), lote.size());

        try {
            this.webClient.post()
                    .uri(optimizadorUrl)
                    .bodyValue(solicitud)
                    .retrieve()
                    .toBodilessEntity()
                    .subscribe(
                            response -> log.info("Optimizador aceptó la solicitud {} ({} entregas)",
                                    planificacionId, lote.size()),
                            error -> {
                                liberarLotePendiente(planificacionId);
                                log.error("Optimizador rechazó la planificación {}: {}",
                                        planificacionId, error.getMessage());
                            });
        } catch (RuntimeException error) {
            liberarLotePendiente(planificacionId);
            throw error;
        }

        return "Solicitud de planificación enviada (" + lote.size() + " entregas, "
                + camionesDisponibles.size() + " camiones; planificación " + planificacionId + ").";
    }

    public void procesarCallbackPlanificador(List<RutaReparto> rutas) {
        procesarCallbackPlanificador(rutas, null);
    }

    public boolean procesarCallbackPlanificador(List<RutaReparto> rutas, String planificacionId) {
        if (planificacionId != null && !planificacionId.isBlank()
                && entregaRepository.findByPlanificacionIdAndEstadoPlanificacion(
                        planificacionId, EstadoPlanificacion.ENVIADA).isEmpty()) {
            log.warn("Callback ignorado: la planificación {} ya fue procesada, venció o no existe", planificacionId);
            return false;
        }
        if (rutas == null || rutas.isEmpty()) {
            if (planificacionId != null && !planificacionId.isBlank()) {
                liberarLotePendiente(planificacionId);
                log.warn("El optimizador rechazó la planificación {}; se liberó el lote", planificacionId);
                return true;
            }
            throw new IllegalArgumentException("El callback debe incluir al menos una ruta.");
        }

        log.info("Callback del planificador: {} rutas recibidas, planificación={}", rutas.size(), planificacionId);

        try {
            for (RutaReparto ruta : rutas) {
                Camion camion = camionRepository.findById(ruta.getPatenteCamion()).orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Camión no encontrado: " + ruta.getPatenteCamion()));

                if (camion.getRutaActiva() != null) {
                    throw new IllegalStateException("El camión " + camion.getPatente() + " ya tiene una ruta activa.");
                }

                ruta.setEntregas(resolverEntregasPersistidas(ruta.getEntregas(), planificacionId));
                if (ruta.getEntregas().isEmpty()) {
                    log.warn("La ruta devuelta para el camión {} no contiene entregas válidas: no se asigna.",
                            ruta.getPatenteCamion());
                    continue;
                }

                // Con el camión asignado (aunque la ruta no haya salido) Donaciones pasa la
                // donación a "Lista para entregar" en el próximo polling.
                ruta.getEntregas().forEach(entrega -> {
                    entrega.confirmarPlanificacion();
                    entrega.asignarCamion(camion.getPatente());
                });
                entregaRepository.saveAll(ruta.getEntregas());
                camion.setRutaActiva(ruta);
                camionRepository.save(camion);
                log.info("Ruta asignada al camión {}: {} entregas, donaciones={}", camion.getPatente(),
                        ruta.getEntregas().size(), ruta.getEntregas().stream().map(Entrega::getDonacionId).toList());
            }
        } catch (RuntimeException error) {
            if (planificacionId != null && !planificacionId.isBlank()) {
                liberarLotePendiente(planificacionId);
            }
            throw error;
        }

        if (planificacionId != null && !planificacionId.isBlank()) {
            liberarLotePendiente(planificacionId);
        }
        return true;
    }

    /**
     * El planificador externo devuelve las mismas entregas que le enviamos, pero como objetos
     * nuevos deserializados del JSON. Hay que volver a vincularlas con las filas ya persistidas:
     * si se deja la instancia del JSON, el cascade de la ruta la inserta como una entrega nueva
     * y la donación termina con entregas duplicadas.
     */
    private List<Entrega> resolverEntregasPersistidas(List<Entrega> entrantes, String planificacionId) {
        List<Entrega> resueltas = new ArrayList<>();
        if (entrantes == null) {
            return resueltas;
        }
        for (Entrega entrante : entrantes) {
            Entrega persistida = buscarEntregaPersistida(entrante, planificacionId);
            if (persistida == null) {
                log.warn("El planificador devolvió una entrega desconocida (id={}, donacionId={}): se ignora.",
                        entrante.getId(), entrante.getDonacionId());
                continue;
            }
            if (planificacionId != null && !planificacionId.isBlank()) {
                if (!planificacionId.equals(persistida.getPlanificacionId())
                        || persistida.getEstadoPlanificacion() != EstadoPlanificacion.ENVIADA) {
                    log.warn("El planificador devolvió una entrega fuera de la planificación (id={}): se ignora.",
                            entrante.getId());
                    continue;
                }
            }
            persistida.setOrdenVisita(entrante.getOrdenVisita());
            resueltas.add(persistida);
        }
        return resueltas;
    }

    private Entrega buscarEntregaPersistida(Entrega entrante, String planificacionId) {
        if (entrante.getId() != null) {
            return entregaRepository.findById(entrante.getId()).orElse(null);
        }
        if (entrante.getDonacionId() == null) {
            return null;
        }
        // Sin id, se resuelve únicamente dentro de las entregas reservadas para este callback.
        return entregaRepository.findByDonacionIdAndEstado(entrante.getDonacionId(), EstadoEntrega.PENDIENTE)
                .stream()
                .filter(entrega -> planificacionId == null || planificacionId.equals(entrega.getPlanificacionId()))
                .min(Comparator.comparing(Entrega::getId))
                .orElse(null);
    }

    private List<Entrega> reservarLote(String planificacionId) {
        List<Entrega> lote = new ArrayList<>(MAX_ENTREGAS_POR_LOTE);
        for (int i = 0; i < MAX_ENTREGAS_POR_LOTE; i++) {
            Criteria disponible = new Criteria().orOperator(
                    Criteria.where("estadoPlanificacion").exists(false),
                    Criteria.where("estadoPlanificacion").is(null),
                    Criteria.where("estadoPlanificacion").is(EstadoPlanificacion.DISPONIBLE));
            Query query = Query.query(new Criteria().andOperator(
                    Criteria.where("estado").is(EstadoEntrega.PENDIENTE),
                    disponible)).with(by(ASC, "fechaCreacion"));
            Update update = new Update()
                    .set("estadoPlanificacion", EstadoPlanificacion.ENVIADA)
                    .set("planificacionId", planificacionId)
                    .set("fechaPlanificacion", LocalDateTime.now());
            Entrega reservada = mongoTemplate.findAndModify(
                    query, update, FindAndModifyOptions.options().returnNew(true), Entrega.class);
            if (reservada == null) {
                break;
            }
            lote.add(reservada);
        }
        return lote;
    }

    private void liberarLotePendiente(String planificacionId) {
        List<Entrega> pendientes = entregaRepository.findByPlanificacionIdAndEstadoPlanificacion(
                planificacionId, EstadoPlanificacion.ENVIADA);
        if (!pendientes.isEmpty()) {
            pendientes.forEach(Entrega::liberarPlanificacion);
            entregaRepository.saveAll(pendientes);
            log.info("Planificación {} liberada: {} entregas disponibles para reintento",
                    planificacionId, pendientes.size());
        }
    }

    public void iniciarRuta(String patente) {
        Camion camion = camionRepository.findById(patente)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Camión no encontrado: " + patente));
 
        RutaReparto ruta = camion.getRutaActiva();
        if (ruta == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "El camión " + patente + " no tiene una ruta activa asignada.");
        }
        if (ruta.getFechaHoraInicio() != null) {
            throw new IllegalStateException("La ruta del camión " + patente + " ya fue iniciada.");
        }
        ruta.setFechaHoraInicio(LocalDateTime.now());
        for (Entrega entrega : ruta.getEntregas()) {
            entrega.asignarCamion(patente); //para llevar registro en el comprobante de entrega
            entrega.CambiarEstado(EstadoEntrega.EN_TRASLADO, null, null);
            entregaRepository.save(entrega);
            camionRepository.save(camion); // MONGO: la fecha de inicio vive en la ruta embebida, hay que guardar el camión
        }

        log.info("Ruta iniciada: Camion {}, {} entregas -> EN_TRASLADO", patente, ruta.getEntregas().size());
    }

    public void actualizarEstadoEntrega(String id, EstadoEntrega nuevoEstado, String fotoUrl, String motivo) {
        Entrega entrega = entregaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Entrega no encontrada: " + id));
        EstadoEntrega anterior = entrega.getEstado();

        entrega.CambiarEstado(nuevoEstado, fotoUrl, motivo);
        entregaRepository.save(entrega);

        log.info("Entrega {} (donacion {}): {} -> {}, motivo={}", entrega.getId(), entrega.getDonacionId(),
                anterior, nuevoEstado, motivo);
 
        if (entrega.EsEstadoTerminal()) {
            liberarCamionSiRutaTerminada(entrega);
        }
    }

    /**
     * MONGO: se busca el camión por la patente guardada en la entrega. Antes se recorrían todos
     * los camiones con contains(), que en Mongo no funciona: cada lectura crea instancias nuevas.
     */
    private void liberarCamionSiRutaTerminada(Entrega entrega) {
        if (entrega.getPatenteCamion() == null) {
            return;
        }
        camionRepository.findById(entrega.getPatenteCamion()).ifPresent(camion -> {
            RutaReparto ruta = camion.getRutaActiva();
            if (ruta != null && ruta.EstaFinalizada()) {
                camion.setRutaActiva(null);   // las entregas siguen en su colección como historial
                camionRepository.save(camion);
                log.info("Camión {} liberado: ruta finalizada", camion.getPatente());
            }
        });
    }

    //admin camiones
    public List<Camion> listarCamiones() {
        return camionRepository.findByActivoTrue(); // MONGO: sin lazy loading, no hace falta inicializar nada
    }

    /**
     * Con open-in-view=false la sesión de Hibernate se cierra al salir del service. Las entregas
     * de la ruta activa son lazy: si no se cargan acá, Jackson falla al serializar el camión
     * (LazyInitializationException) mientras el camión tiene una ruta asignada.
     */
    private void inicializarRutaActiva(Camion camion) {
        if (camion.getRutaActiva() != null) {
            camion.getRutaActiva().getEntregas().size();
        }
    }
 
    /**
     * Un camión nuevo arranca en el depósito, así aparece en el mapa desde el primer momento.
     * Si la patente pertenece a un camión dado de baja, se lo reactiva con los datos nuevos
     * (la patente es el id: no puede haber dos documentos con la misma).
     */
    public Camion crearCamion(CamionDTO dto) {
        String patente = Camion.normalizarPatente(dto.getPatente());
        Camion existente = camionRepository.findById(patente).orElse(null);
        if (existente != null && Boolean.TRUE.equals(existente.getActivo())) {
            throw new IllegalStateException("Ya existe un camión con patente: " + patente);
        }

        Camion camion;
        if (existente != null) {
            camion = existente;
            camion.setCapacidadVolumen(dto.getCapacidadVolumen());
            camion.setAltura(dto.getAltura());
            camion.setCapacidadCarga(dto.getCapacidadCarga());
            camion.setRutaActiva(null);
            camion.setActivo(true);
            log.info("Camión {} reactivado", patente);
        } else {
            camion = new Camion(patente, dto.getCapacidadVolumen(), dto.getAltura(), dto.getCapacidadCarga());
        }
        camion.ubicarEn(depositoLatitud, depositoLongitud, LocalDateTime.now());
        return camionRepository.save(camion);
    }
 
    public Camion modificarCamion(String patente, CamionDTO dto) {
        Camion camion = camionRepository.findById(patente)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Camión no encontrado: " + patente));
 
        camion.setCapacidadVolumen(dto.getCapacidadVolumen());
        camion.setAltura(dto.getAltura());
        camion.setCapacidadCarga(dto.getCapacidadCarga());
        Camion guardado = camionRepository.save(camion);
        inicializarRutaActiva(guardado);
        return guardado;
    }
 
    /**
     * Un camión se puede dar de baja aunque esté en trayecto (choque, avería, etc.):
     * - las entregas EN_TRASLADO pasan a NO_RECIBIDA con el motivo, así Donaciones avisa a la entidad,
     *   al donante y a los administradores, y se replanifican como cualquier entrega no recibida;
     * - las entregas que todavía no salieron (PENDIENTE) pierden su orden de visita y quedan para el
     *   próximo lote;
     * - las ya terminadas no se tocan: quedan como historial.
     */
    public void darDeBajaCamion(String patente, String motivo) {
        Camion camion = camionRepository.findById(patente)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Camión no encontrado: " + patente));

        RutaReparto ruta = camion.getRutaActiva();
        if (ruta != null) {
            String detalle = "Camión " + patente + " dado de baja en trayecto"
                    + (motivo != null && !motivo.isBlank() ? ": " + motivo.trim() : "");
            for (Entrega entrega : ruta.getEntregas()) {
                if (entrega.getEstado() == EstadoEntrega.EN_TRASLADO) {
                    entrega.CambiarEstado(EstadoEntrega.NO_RECIBIDA, null, detalle);
                    entregaRepository.save(entrega);
                } else if (entrega.getEstado() == EstadoEntrega.PENDIENTE) {
                    // Vuelve a quedar disponible (y sin camión) para el próximo lote; si quedaba
                    // ASIGNADA, reservarLote no la volvía a tomar nunca.
                    entrega.setOrdenVisita(null);
                    entrega.liberarPlanificacion();
                    entregaRepository.save(entrega);
                }
            }
            camion.setRutaActiva(null);
        }

        camion.setActivo(false);
        camionRepository.save(camion);
    }

    //seguimiento tiempo real
    public void actualizarUbicacionCamion(String patente, Double latitud, Double longitud) {
        Camion camion = camionRepository.findById(patente)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Camión no encontrado: " + patente));
 
        camion.ubicarEn(latitud, longitud, LocalDateTime.now());
        camionRepository.save(camion);
    }

    //para los otros servicios
    public Entrega ConsultarEntrega(String id) {
        return entregaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Entrega no encontrada: " + id));
    }
 
    /**
     * Camión que lleva la entrega, para mostrarlo en el seguimiento público. Sólo mientras la
     * entrega está en traslado: antes no salió y después la ubicación ya no tiene que ver con ella.
     */
    public Camion camionEnTrasladoDeEntrega(String entregaId) {
        Entrega entrega = ConsultarEntrega(entregaId);
        if (entrega.getEstado() != EstadoEntrega.EN_TRASLADO || entrega.getPatenteCamion() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La entrega " + entregaId + " no está en traslado.");
        }
        return camionRepository.findById(entrega.getPatenteCamion())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Camión no encontrado: " + entrega.getPatenteCamion()));
    }

    public RutaReparto ConsultarRutaActiva(String patente) {
        Camion camion = camionRepository.findById(patente)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Camión no encontrado: " + patente));
        RutaReparto ruta = camion.getRutaActiva();
        if (ruta != null) {
            ruta.getEntregas().size();
        }
        return ruta;
    }

    public List<Entrega> listarEntregas(EstadoEntrega estado) {
        if (estado == null) {
            return entregaRepository.findAll();
        }
        return entregaRepository.findByEstado(estado);
    }

    public List<Entrega> buscarEntregas(EstadoEntrega estado, String donacionId, String patenteCamion) {
        List<Criteria> filtros = new ArrayList<>();
        if (estado != null) {
            filtros.add(Criteria.where("estado").is(estado));
        }
        if (donacionId != null && !donacionId.isBlank()) {
            filtros.add(Criteria.where("donacionId").is(donacionId.trim()));
        }
        if (patenteCamion != null && !patenteCamion.isBlank()) {
            filtros.add(Criteria.where("patenteCamion").is(patenteCamion.trim().toUpperCase(Locale.ROOT)));
        }

        Query consulta = new Query();
        if (filtros.size() == 1) {
            consulta.addCriteria(filtros.get(0));
        } else if (filtros.size() > 1) {
            consulta.addCriteria(new Criteria().andOperator(filtros.toArray(new Criteria[0])));
        }
        return mongoTemplate.find(consulta, Entrega.class);
    }

    public List<RutaReparto> listarRutasActivas() {
        return camionRepository.findByRutaActivaIsNotNull().stream()
                .map(Camion::getRutaActiva)
                .peek(ruta -> ruta.getEntregas().size())
                .toList();
    }
}
