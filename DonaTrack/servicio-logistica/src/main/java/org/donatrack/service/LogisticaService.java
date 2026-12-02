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
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service   // MONGO: sin @Transactional (cada save en Mongo es atómico por documento)
public class LogisticaService {

    private static final Logger log = LoggerFactory.getLogger(LogisticaService.class);

    private final EntregaRepository entregaRepository;
    private final CamionRepository camionRepository;
    private final MongoTemplate mongoTemplate;
    private final WebClient webClient;

    @Value("${optimizador.api.url:https://api.optimizador-externo.com/v1/planificar}")
    private String optimizadorUrl;

    @Value("${logistica.callback.url:https://tuservicio.donatrack.org/api/logistica/callback-planificador}")
    private String urlCallback;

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

    

//    public void registrarNuevasEntregas(List<Entrega> nuevasEntregas) {
//        entregaRepository.saveAll(nuevasEntregas);
//    }

    public void registrarNuevasEntregas(List<EntregaEntranteDTO> entregas) {
        List<Entrega> nuevas = entregas.stream()
                .map(dto -> new Entrega(dto.getDonacionId(), dto.getDireccionDestino()))
                .toList();
        entregaRepository.saveAll(nuevas);
        log.info("Recibidas {} entregas nuevas desde Donaciones: donaciones={}", nuevas.size(),
                nuevas.stream().map(Entrega::getDonacionId).toList());
    }

    public String planificarRutasDelDia() {
        List<Entrega> entregasPendientes = entregaRepository.findByEstado(EstadoEntrega.PENDIENTE);
        // Los camiones dados de baja quedan sin ruta: sin filtrar por activo, se volverían a planificar.
        List<Camion> camionesDisponibles = camionRepository.findByRutaActivaIsNullAndActivoTrue();

        if (entregasPendientes.isEmpty()) {
            log.info("Planificación omitida: no hay entregas pendientes");
            return "No hay entregas pendientes para planificar.";
        }
        if (camionesDisponibles.isEmpty()) {
            log.warn("Planificación omitida: no hay camiones disponibles ({} entregas pendientes)", entregasPendientes.size());
            return "No hay camiones disponibles para planificar.";
        }

        List<Entrega> lote = entregasPendientes.size() > MAX_ENTREGAS_POR_LOTE
                ? entregasPendientes.subList(0, MAX_ENTREGAS_POR_LOTE)
                : entregasPendientes;
        if (entregasPendientes.size() > lote.size()) {
            // El proveedor procesa como máximo 100 entregas por ejecución (Entrega 3).
            log.warn("Planificación: quedan {} entregas para el próximo lote (máximo {} por ejecución)",
                    entregasPendientes.size() - lote.size(), MAX_ENTREGAS_POR_LOTE);
        }

        SolicitudOptimizadorDTO solicitud = new SolicitudOptimizadorDTO(camionesDisponibles, lote, urlCallback);
        log.info("Planificación: pendientes={}, camiones={}, lote={}",
                entregasPendientes.size(), camionesDisponibles.size(), lote.size());

        this.webClient.post()
                .uri(optimizadorUrl)
                .bodyValue(solicitud)
                .retrieve()
                .toBodilessEntity()
                .subscribe(
                    response -> log.info("Optimizador aceptó la solicitud de planificación ({} entregas)", lote.size()),
                    error -> log.error("Optimizador no disponible: {}", error.getMessage())
                );

        return "Solicitud de planificación enviada (" + lote.size() + " entregas, " + camionesDisponibles.size() + " camiones).";
    }

    public void procesarCallbackPlanificador(List<RutaReparto> rutas) {

        log.info("Callback del planificador: {} rutas recibidas", rutas.size());

        for (RutaReparto ruta : rutas) {
            Camion camion = camionRepository.findById(ruta.getPatenteCamion()).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + ruta.getPatenteCamion()));

            if (camion.getRutaActiva() != null) {
                throw new IllegalStateException("El camión " + camion.getPatente() + " ya tiene una ruta activa.");
            }

            ruta.setEntregas(resolverEntregasPersistidas(ruta.getEntregas()));
            if (ruta.getEntregas().isEmpty()) {
                log.warn("La ruta devuelta para el camión {} no contiene ninguna entrega conocida: no se asigna.",
                        ruta.getPatenteCamion());
                continue;
            }
            
            entregaRepository.saveAll(ruta.getEntregas()); // MONGO: sin cascade, el ordenVisita se guarda explícito
            camion.setRutaActiva(ruta);
            camionRepository.save(camion);
            log.info("Ruta asignada al camión {}: {} entregas, donaciones={}", camion.getPatente(),
                    ruta.getEntregas().size(), ruta.getEntregas().stream().map(Entrega::getDonacionId).toList());
        }
    }

    /**
     * El planificador externo devuelve las mismas entregas que le enviamos, pero como objetos
     * nuevos deserializados del JSON. Hay que volver a vincularlas con las filas ya persistidas:
     * si se deja la instancia del JSON, el cascade de la ruta la inserta como una entrega nueva
     * y la donación termina con entregas duplicadas.
     */
    private List<Entrega> resolverEntregasPersistidas(List<Entrega> entrantes) {
        List<Entrega> resueltas = new ArrayList<>();
        if (entrantes == null) {
            return resueltas;
        }
        for (Entrega entrante : entrantes) {
            Entrega persistida = buscarEntregaPersistida(entrante);
            if (persistida == null) {
                log.warn("El planificador devolvió una entrega desconocida (id={}, donacionId={}): se ignora.",
                        entrante.getId(), entrante.getDonacionId());
                continue;
            }
            persistida.setOrdenVisita(entrante.getOrdenVisita());
            resueltas.add(persistida);
        }
        return resueltas;
    }

    private Entrega buscarEntregaPersistida(Entrega entrante) {
        if (entrante.getId() != null) {
            return entregaRepository.findById(entrante.getId()).orElse(null);
        }
        if (entrante.getDonacionId() == null) {
            return null;
        }
        // Sin id, la entrega se identifica por su donación entre las que siguen pendientes.
        return entregaRepository.findByDonacionIdAndEstado(entrante.getDonacionId(), EstadoEntrega.PENDIENTE)
                .stream()
                .min(Comparator.comparing(Entrega::getId))
                .orElse(null);
    }

    public void iniciarRuta(String patente) {
        Camion camion = camionRepository.findById(patente).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + patente));
 
        RutaReparto ruta = camion.getRutaActiva();
        if (ruta == null) {
            throw new RuntimeException("El camión " + patente + " no tiene una ruta activa asignada.");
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
        Entrega entrega = entregaRepository.findById(id).orElseThrow(() -> new RuntimeException("Entrega no encontrada: " + id));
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
 
    public Camion crearCamion(CamionDTO dto) {
        String patente = Camion.normalizarPatente(dto.getPatente());
        if (camionRepository.existsById(patente)) {
            throw new IllegalStateException("Ya existe un camión con patente: " + patente);
        }
        Camion camion = new Camion(patente, dto.getCapacidadVolumen(), dto.getAltura(), dto.getCapacidadCarga());
        return camionRepository.save(camion);
    }
 
    public Camion modificarCamion(String patente, CamionDTO dto) {
        Camion camion = camionRepository.findById(patente).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + patente));
 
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
        Camion camion = camionRepository.findById(patente).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + patente));

        RutaReparto ruta = camion.getRutaActiva();
        if (ruta != null) {
            String detalle = "Camión " + patente + " dado de baja en trayecto"
                    + (motivo != null && !motivo.isBlank() ? ": " + motivo.trim() : "");
            for (Entrega entrega : ruta.getEntregas()) {
                if (entrega.getEstado() == EstadoEntrega.EN_TRASLADO) {
                    entrega.CambiarEstado(EstadoEntrega.NO_RECIBIDA, null, detalle);
                    entregaRepository.save(entrega);
                } else if (entrega.getEstado() == EstadoEntrega.PENDIENTE) {
                    entrega.setOrdenVisita(null);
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
        Camion camion = camionRepository.findById(patente).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + patente));
 
        camion.setLatitud(latitud);
        camion.setLongitud(longitud);
        camion.setUltimaActualizacionUbicacion(LocalDateTime.now());
        camionRepository.save(camion);
    }

    //para los otros servicios
    public Entrega ConsultarEntrega(String id) {
        return entregaRepository.findById(id).orElseThrow(() -> new RuntimeException("Entrega no encontrada: " + id));
    }
 
    public RutaReparto ConsultarRutaActiva(String patente) {
        Camion camion = camionRepository.findById(patente).orElseThrow(() -> new RuntimeException("Camión no encontrado: " + patente));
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
