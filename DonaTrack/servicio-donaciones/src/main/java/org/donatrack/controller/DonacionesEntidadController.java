package org.donatrack.controller;

import java.util.List;

import org.donatrack.controller.dto.PaginaDTO;
import org.donatrack.controller.dto.Donaciones.DonacionDTO;
import org.donatrack.config.IdentidadAutenticada;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.service.AsignacionesService;
import org.donatrack.service.EntidadesBeneficiariasService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Donaciones asignadas a una entidad beneficiaria. Está separado de EntidadesBeneficiariasController
// para que el flujo de asignación no edite el controller de otro flujo.
@Tag(name = "Entidades beneficiarias")
@RestController
@CrossOrigin(origins = "*")
public class DonacionesEntidadController {

    private final AsignacionesService asignacionesService;
    private final EntidadesBeneficiariasService entidadesBeneficiariasService;

    public DonacionesEntidadController(AsignacionesService asignacionesService,
                                       EntidadesBeneficiariasService entidadesBeneficiariasService) {
        this.asignacionesService = asignacionesService;
        this.entidadesBeneficiariasService = entidadesBeneficiariasService;
    }

    // http://localhost:8080/api/entidades-beneficiarias/4/donaciones?estado=ASIGNACION_REALIZADA&estado=EN_TRASLADO&page=0&size=20 -> GET
    // 404 si la entidad no existe.
    @Operation(summary = "Listar las donaciones asignadas a una entidad",
            description = "Paginadas; las que cambiaron de estado más recientemente van primero.")
    @ApiResponse(responseCode = "200", description = "Página de donaciones")
    @ApiResponse(responseCode = "404", description = "La entidad no existe")
    @GetMapping("/api/entidades-beneficiarias/{id}/donaciones")
    public ResponseEntity<PaginaDTO<DonacionDTO>> obtenerDonaciones(
            @PathVariable Long id,
            @Parameter(description = "Filtra por estado; se puede repetir") @RequestParam(name = "estado", required = false) List<TipoEstado> estados,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            JwtAuthenticationToken autenticacion) {
        if (!IdentidadAutenticada.esAdmin(autenticacion)) {
            EntidadBeneficiaria propia = entidadesBeneficiariasService
                    .obtenerPorIdentidad(autenticacion.getToken().getSubject());
            if (propia == null || !id.equals(propia.getId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
        }
        return asignacionesService.obtenerDonacionesDeEntidad(id, estados, page, size)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
