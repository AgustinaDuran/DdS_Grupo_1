package org.donatrack.controller;

import org.donatrack.controller.dto.ActualizarEntregaDTO;
import org.donatrack.controller.dto.ActualizarRutaDTO;
import org.donatrack.controller.dto.CamionDTO;
import org.donatrack.controller.dto.DepositoDTO;
import org.donatrack.controller.dto.UbicacionDTO;
import org.donatrack.model.Camion;
import org.donatrack.model.Entrega;
import org.donatrack.model.EstadoEntrega;
import org.donatrack.model.RutaReparto;
import org.donatrack.service.LogisticaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/logistica")
@CrossOrigin(origins = "*")
public class LogisticaController {

    private static final Set<EstadoEntrega> ESTADOS_DE_LA_ENTIDAD = EnumSet.of(EstadoEntrega.ENTREGADA, EstadoEntrega.NO_RECIBIDA);

    @Autowired
    private LogisticaService logisticaService;

    private static boolean esAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(autoridad -> "ROLE_ADMIN".equals(autoridad.getAuthority()));
    }

    @PostMapping("/entregas")
    public ResponseEntity<String> recibirNuevasEntregas(@RequestBody DepositoDTO depositoDTO) {
        logisticaService.registrarNuevasEntregas(depositoDTO.getEntregas());
        return ResponseEntity.ok("Entregas registradas correctamente en Logística.");
    }

    //armado lotes: crea una solicitud de planificación; el resultado llega después por callback (POST /rutas)
    @PostMapping("/planificaciones")
    public ResponseEntity<String> planificarRutas() {
        String resultado = logisticaService.planificarRutasDelDia();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(resultado);
    }

    // Webhook/Callback público para que el servicio externo devuelva el diseño de mapas óptimo
    @PostMapping("/rutas")
    public ResponseEntity<String> recibirCallbackPlanificador(
            @RequestBody List<RutaReparto> rutas,
            @RequestParam(required = false) String planificacionId) {
        boolean procesado = logisticaService.procesarCallbackPlanificador(rutas, planificacionId);
        if (!procesado) {
            return ResponseEntity.ok("Callback ignorado: el lote ya fue procesado o venció.");
        }
        if (rutas == null || rutas.isEmpty()) {
            return ResponseEntity.ok("Planificación rechazada; el lote quedó disponible para reintento.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body("Rutas procesadas y asignadas exitosamente.");
    }

    @PatchMapping("/camiones/{patente}/ruta-activa")
    public ResponseEntity<String> iniciarRuta(@PathVariable String patente, @RequestBody ActualizarRutaDTO actualizarRutaDTO) {
        if (!ActualizarRutaDTO.EN_CURSO.equals(actualizarRutaDTO.getEstado())) {
            return ResponseEntity.badRequest().body("El único estado admitido para la ruta activa es " + ActualizarRutaDTO.EN_CURSO + ".");
        }
        logisticaService.iniciarRuta(patente);
        return ResponseEntity.ok("Ruta iniciada. Entregas en estado EN_TRASLADO.");
    }

    /**
     * El admin puede llevar la entrega a cualquier estado válido. La entidad solo puede confirmar
     * la recepción (ENTREGADA) o avisar que no la recibió (NO_RECIBIDA).
     */
    @PutMapping("/entregas/{id}/estado")
    public ResponseEntity<String> cambiarEstadoEntrega(
            @PathVariable String id,
            @RequestParam EstadoEntrega nuevoEstado,
            @RequestParam(required = false) String fotoUrl,
            @RequestParam(required = false) String motivo,
            Authentication authentication) {

        if (!esAdmin(authentication) && !ESTADOS_DE_LA_ENTIDAD.contains(nuevoEstado)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("La entidad solo puede confirmar la recepción o informar que no la recibió.");
        }

        logisticaService.actualizarEstadoEntrega(id, nuevoEstado, fotoUrl, motivo);
        return ResponseEntity.ok("Estado de la entrega " + id + " actualizado a " + nuevoEstado);
    }

    //admin camiones
    @GetMapping("/camiones")
    public ResponseEntity<List<Camion>> listarCamiones() {
        return ResponseEntity.ok(logisticaService.listarCamiones());
    }
 
    @PostMapping("/camiones")
    public ResponseEntity<Camion> crearCamion(@RequestBody CamionDTO camionDTO) {
        return ResponseEntity.ok(logisticaService.crearCamion(camionDTO));
    }
 
    @PutMapping("/camiones/{patente}")
    public ResponseEntity<Camion> modificarCamion(@PathVariable String patente, @RequestBody CamionDTO camionDTO) {
        return ResponseEntity.ok(logisticaService.modificarCamion(patente, camionDTO));
    }
 
    @DeleteMapping("/camiones/{patente}")
    public ResponseEntity<String> darDeBajaCamion(@PathVariable String patente,
                                                  @RequestParam(required = false) String motivo) {
        logisticaService.darDeBajaCamion(patente, motivo);
        return ResponseEntity.ok("Camión " + patente + " dado de baja correctamente.");
    }

    //seguimiento tiempo real
    @PutMapping("/camiones/{patente}/ubicacion")
    public ResponseEntity<String> actualizarUbicacion(@PathVariable String patente, @RequestBody UbicacionDTO ubicacionDTO) {
        logisticaService.actualizarUbicacionCamion(patente, ubicacionDTO.getLatitud(), ubicacionDTO.getLongitud());
        return ResponseEntity.ok("Ubicación del camión " + patente + " actualizada.");
    }

    //para otros servicios
    @GetMapping("/entregas/{id}")
    public ResponseEntity<Entrega> consultarEntrega(@PathVariable String id) {
        return ResponseEntity.ok(logisticaService.ConsultarEntrega(id));
    }
    // ?donacionId=N la usa la página pública de seguimiento del front para encontrar la entrega
    // de una donación (puede haber más de una si hubo reintentos).
    @GetMapping("/entregas")
    public ResponseEntity<List<Entrega>> listarEntregas(@RequestParam(required = false) EstadoEntrega estado,
                                                        @RequestParam(required = false) String donacionId) {
        if (donacionId != null && !donacionId.isBlank()) {
            return ResponseEntity.ok(logisticaService.buscarEntregas(estado, donacionId, null));
        }
        return ResponseEntity.ok(logisticaService.listarEntregas(estado));
    }

    // Ubicación del camión que lleva la entrega, sólo mientras está en traslado (seguimiento público).
    @GetMapping("/entregas/{id}/ubicacion-camion")
    public ResponseEntity<Map<String, Object>> ubicacionCamionDeEntrega(@PathVariable String id) {
        Camion camion = logisticaService.camionEnTrasladoDeEntrega(id);
        Map<String, Object> ubicacion = new LinkedHashMap<>();
        ubicacion.put("patente", camion.getPatente());
        ubicacion.put("latitud", camion.getLatitud());
        ubicacion.put("longitud", camion.getLongitud());
        ubicacion.put("ultimaActualizacion", camion.getUltimaActualizacionUbicacion());
        return ResponseEntity.ok(ubicacion);
    }
 
    @GetMapping("/camiones/{patente}/ruta-activa")
    public ResponseEntity<RutaReparto> consultarRutaActiva(@PathVariable String patente) {
        return ResponseEntity.ok(logisticaService.ConsultarRutaActiva(patente));
    }

    @GetMapping("/rutas-activas")
    public ResponseEntity<List<RutaReparto>> listarRutasActivas() {
        return ResponseEntity.ok(logisticaService.listarRutasActivas());
    }
}