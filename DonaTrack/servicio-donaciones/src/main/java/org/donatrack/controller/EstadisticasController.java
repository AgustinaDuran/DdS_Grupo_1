package org.donatrack.controller;

import org.donatrack.controller.dto.EstadisticasPublicasDTO;
import org.donatrack.service.EstadisticasPublicasService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping("/api/estadisticas")
@CrossOrigin(origins = "*")
public class EstadisticasController {

    private final EstadisticasPublicasService estadisticasService;

    public EstadisticasController(EstadisticasPublicasService estadisticasService) {
        this.estadisticasService = estadisticasService;
    }

    // http://localhost:8080/api/estadisticas/publicas -> GET (público)
    @Operation(summary = "Estadísticas públicas de la landing",
            description = "Donaciones realizadas y entidades beneficiadas en los últimos 30 días. Solo totales, sin datos personales.")
    @GetMapping("/publicas")
    public ResponseEntity<EstadisticasPublicasDTO> obtenerPublicas() {
        return ResponseEntity.ok(estadisticasService.obtener());
    }
}
