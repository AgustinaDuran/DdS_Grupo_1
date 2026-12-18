package org.donatrack.controller;

import org.donatrack.controller.dto.*;
import org.donatrack.controller.exception.RecursoNoEncontradoException;
import org.donatrack.service.AnaliticaService;
import org.donatrack.service.DonanteOwnershipService;
import org.donatrack.service.RankingProgramadoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/incentivos")
@CrossOrigin(origins = "*")
public class IncentivosController {

    private static final String PERIODO_ULTIMO = "ultimo";

    private final AnaliticaService analiticaService;
    private final RankingProgramadoService rankingProgramadoService;
    private final DonanteOwnershipService donanteOwnershipService;

    public IncentivosController(AnaliticaService analiticaService,
                                RankingProgramadoService rankingProgramadoService,
                                DonanteOwnershipService donanteOwnershipService) {
        this.analiticaService = analiticaService;
        this.rankingProgramadoService = rankingProgramadoService;
        this.donanteOwnershipService = donanteOwnershipService;
    }

    //http://localhost:8080/api/incentivos/donantes/{donanteId}/perfil-analitico
    @GetMapping("/donantes/{donanteId}/perfil-analitico")
    public ResponseEntity<PerfilAnaliticoDTO> ObtenerPerfil(@PathVariable Long donanteId,
                                                            JwtAuthenticationToken autenticacion) {
        if (!donanteOwnershipService.puedeConsultar(donanteId, autenticacion)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(this.analiticaService.ObtenerEstadisticasGenerales(donanteId));
    }

    //http://localhost:8080/api/incentivos/donantes/{donanteId}/donaciones
    @PostMapping("/donantes/{donanteId}/donaciones")
    public ResponseEntity<String> RecibirNuevaDonacion(
        @PathVariable Long donanteId,
        @RequestBody DonacionDTO nuevaDonacion) {

        analiticaService.RegistrarDonacionDeUsuario(donanteId, nuevaDonacion);

        return ResponseEntity.status(HttpStatus.CREATED).body("Donación procesada en Incentivos con éxito");
    }

    //http://localhost:8080/api/incentivos/donantes/{donanteId}/misiones-progreso
    @GetMapping("/donantes/{donanteId}/misiones-progreso")
    public ResponseEntity<List<MisionProgresoDTO>> ObtenerMisiones(@PathVariable Long donanteId,
                                                                   JwtAuthenticationToken autenticacion) {
        if (!donanteOwnershipService.puedeConsultar(donanteId, autenticacion)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(this.analiticaService.ObtenerProgresoMisiones(donanteId));
    }

    //http://localhost:8080/api/incentivos/donantes/{donanteId}/vitrina
    @GetMapping("/donantes/{donanteId}/vitrina")
    public ResponseEntity<List<InsigniaDTO>> ObtenerVitrina(@PathVariable Long donanteId,
                                                            JwtAuthenticationToken autenticacion) {
        if (!donanteOwnershipService.puedeConsultar(donanteId, autenticacion)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(this.analiticaService.ObtenerInsignias(donanteId));
    }
    //http://localhost:8080/api/incentivos/rankings/{periodo}/destacados  (periodo = yyyy-MM o "ultimo" para el mes anterior)
    @GetMapping("/rankings/{periodo}/destacados")
    public ResponseEntity<PodioMensualDTO> ObtenerPodioDestacado(@PathVariable String periodo) {
        return ResponseEntity.ok(this.analiticaService.ObtenerPodioDestacadoDelMes(parsearPeriodo(periodo)));
    }

    /** Lista los meses disponibles para que Administración pueda consultar el historial. */
    @GetMapping("/rankings")
    public ResponseEntity<List<String>> ObtenerPeriodosDeRanking() {
        return ResponseEntity.ok(this.analiticaService.ObtenerPeriodosDeRanking());
    }

    // PUT idempotente: genera (o regenera) el ranking del período indicado
    @PutMapping("/rankings/{periodo}")
    public ResponseEntity<PodioMensualDTO> GenerarRankingManual(@PathVariable String periodo) {
        YearMonth mes = parsearPeriodo(periodo);
        rankingProgramadoService.GenerarRankingDe(mes);
        return ResponseEntity.ok(this.analiticaService.ObtenerPodioDestacadoDelMes(mes));
    }

    private YearMonth parsearPeriodo(String periodo) {
        return (periodo == null || periodo.isBlank() || periodo.trim().equalsIgnoreCase(PERIODO_ULTIMO))
                ? YearMonth.now().minusMonths(1)
                : YearMonth.parse(periodo.trim());
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<Map<String, Object>> manejarRecursoNoEncontrado(RecursoNoEncontradoException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                "status", HttpStatus.NOT_FOUND.value(),
                "error", "Not Found",
                "message", exception.getMessage()
        ));
    }

    @ExceptionHandler(DateTimeParseException.class)
    public ResponseEntity<Map<String, Object>> manejarPeriodoInvalido(DateTimeParseException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", HttpStatus.BAD_REQUEST.value(),
                "error", "Bad Request",
                "message", "El parámetro 'periodo' debe tener el formato yyyy-MM"
        ));
    }
}
