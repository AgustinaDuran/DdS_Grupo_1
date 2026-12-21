package org.donatrack.controller;
import org.donatrack.config.IdentidadAutenticada;
import org.donatrack.controller.dto.Necesidad.*;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.necesidades.Necesidad;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.donatrack.service.EntidadesBeneficiariasService;
import org.donatrack.service.NecesidadesService;

import java.util.ArrayList;
import java.util.List;


@RestController
@RequestMapping("/api/necesidades")
@CrossOrigin(origins = "*")
public class NecesidadesController {

    private final NecesidadesService necesidadesService;
    private final EntidadesBeneficiariasService entidadesBeneficiariasService;

    public NecesidadesController(NecesidadesService necesidadesService,
                                 EntidadesBeneficiariasService entidadesBeneficiariasService) {
        this.necesidadesService = necesidadesService;
        this.entidadesBeneficiariasService = entidadesBeneficiariasService;
    }


    @GetMapping // ResponseEntity<TipoDeDato>
    public ResponseEntity<List<NecesidadDTO>> obtenerNecesidades(
        FiltrosNecesidadDTO filtrosNecesidadDTO
    ) {
        List<Necesidad> necesidades = necesidadesService.obtenerNecesidades(filtrosNecesidadDTO);
        List<NecesidadDTO> necesidadDTOs = new ArrayList<>();

        for (Necesidad necesidad : necesidades) {
            NecesidadDTO necesidadDTO = new NecesidadDTO(necesidad);
            necesidadDTOs.add(necesidadDTO);
        }
        return ResponseEntity.ok(necesidadDTOs);
    }
    //http://localhost:8080/api/necesidades -> POST
    // Una entidad solo registra necesidades propias; el admin, para cualquier entidad.
    @PostMapping
    public ResponseEntity<NecesidadDTO> recibirNuevaNecesidad(
        @RequestBody CrearNecesidadDTO nuevaNecesidad, JwtAuthenticationToken autenticacion) {

        if (!IdentidadAutenticada.esAdmin(autenticacion)) {
            EntidadBeneficiaria propia = entidadPropia(autenticacion);
            if (propia == null
                    || (nuevaNecesidad.getEntidadId() != null && !nuevaNecesidad.getEntidadId().equals(propia.getId()))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            nuevaNecesidad.setEntidadId(propia.getId());
        }

        Necesidad necesidad = necesidadesService.registrarNecesidad(nuevaNecesidad);

        return ResponseEntity.status(HttpStatus.CREATED).body(new NecesidadDTO(necesidad));
    }

    @GetMapping("/{id}")
    public ResponseEntity<NecesidadDTO> obtenerNecesidadPorId(@PathVariable Long id) {
        Necesidad necesidad = necesidadesService.obtenerNecesidadPorId(id);
        if (necesidad != null) {
            NecesidadDTO necesidadDTO = new NecesidadDTO(necesidad);
            return ResponseEntity.ok(necesidadDTO);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<NecesidadDTO> actualizarNecesidad(@PathVariable Long id,
                                                            @RequestBody ActualizarNecesidadDTO datosActualizacion,
                                                            JwtAuthenticationToken autenticacion) {
        if (!puedeGestionar(autenticacion, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Necesidad necesidad = necesidadesService.actualizarNecesidad(id, datosActualizacion);
        return ResponseEntity.ok(new NecesidadDTO(necesidad));
    }

    // Baja de una necesidad que todavía no se satisfizo (409 si ya se satisfizo).
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarNecesidad(@PathVariable Long id, JwtAuthenticationToken autenticacion) {
        if (!puedeGestionar(autenticacion, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        necesidadesService.eliminarNecesidadPorId(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * El admin gestiona cualquier necesidad; una entidad, solo las suyas. Si la necesidad no existe
     * se deja seguir para que el servicio responda 404.
     */
    private boolean puedeGestionar(JwtAuthenticationToken autenticacion, Long necesidadId) {
        if (IdentidadAutenticada.esAdmin(autenticacion)) {
            return true;
        }
        Necesidad necesidad = necesidadesService.obtenerNecesidadPorId(necesidadId);
        if (necesidad == null) {
            return true;
        }
        EntidadBeneficiaria propia = entidadPropia(autenticacion);
        return propia != null && necesidad.getEntidad() != null
                && propia.getId() != null && propia.getId().equals(necesidad.getEntidad().getId());
    }

    private EntidadBeneficiaria entidadPropia(JwtAuthenticationToken autenticacion) {
        if (autenticacion == null) {
            return null;
        }
        return entidadesBeneficiariasService.obtenerPorIdentidad(autenticacion.getToken().getSubject());
    }

}
