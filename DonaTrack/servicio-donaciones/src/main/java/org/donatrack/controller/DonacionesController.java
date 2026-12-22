package org.donatrack.controller;
import org.donatrack.controller.dto.Donaciones.ActualizarDonacionDTO;
import org.donatrack.controller.dto.Donaciones.CrearDonacionDTO;
import org.donatrack.controller.dto.Donaciones.DonacionDTO;
import org.donatrack.controller.dto.Donaciones.FiltrosDonacionDTO;
import org.donatrack.controller.dto.Donaciones.SeguimientoDTO;
import org.donatrack.dominio.donacion.Donacion;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.donatrack.service.DonacionesService;
import org.donatrack.service.excepciones.DonacionNoEncontradaException;

import java.util.ArrayList;
import java.util.List;


@RestController
@RequestMapping("/api/donaciones")
@CrossOrigin(origins = "*")
public class DonacionesController {

    private final DonacionesService donacionesService;

    public DonacionesController(DonacionesService donacionesService) {
        this.donacionesService = donacionesService;
    }

    //http://localhost:8080/api/donaciones -> GET
    @GetMapping // ResponseEntity<TipoDeDato>
    public ResponseEntity<List<DonacionDTO>> obtenerDonaciones(
        FiltrosDonacionDTO filtrosDonacionesDTO
    ) {
        List<Donacion> donaciones = donacionesService.obtenerDonaciones(filtrosDonacionesDTO);
        return ResponseEntity.ok(aDTOs(donaciones));
    }

    //http://localhost:8080/api/donaciones -> POST
    // La donación se segmenta por subcategoría, por eso se devuelve la lista de donaciones creadas.
    @PostMapping
    public ResponseEntity<List<DonacionDTO>> recibirNuevaDonacion(
        @RequestBody CrearDonacionDTO nuevaDonacion) {

        List<Donacion> creadas = donacionesService.registrarDonacion(nuevaDonacion);

        return ResponseEntity.status(HttpStatus.CREATED).body(aDTOs(creadas));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DonacionDTO> obtenerDonacionPorId(@PathVariable Long id) {
        Donacion donacion = donacionesService.obtenerDonacionPorId(id);
        if (donacion == null) {
            // Con ErrorDTO (codigo + mensaje), igual que el resto de los 404: el seguimiento público
            // y los paneles muestran el mensaje en vez de un 404 sin cuerpo.
            throw new DonacionNoEncontradaException("No existe una donación con el número " + id + ".");
        }
        return ResponseEntity.ok(new DonacionDTO(donacion));
    }

    // http://localhost:8080/api/donaciones/seguimiento/K7Q2M9XD4P -> GET (público)
    // Seguimiento sin sesión con el código que llega en los mails. No expone datos de la persona donante.
    @GetMapping("/seguimiento/{codigo}")
    public ResponseEntity<SeguimientoDTO> obtenerSeguimiento(@PathVariable String codigo) {
        Donacion donacion = donacionesService.obtenerDonacionPorCodigoSeguimiento(codigo);
        if (donacion == null) {
            throw new DonacionNoEncontradaException("No existe una donación con ese código de seguimiento.");
        }
        return ResponseEntity.ok(new SeguimientoDTO(donacion));
    }

    // Los estados de entrega se sincronizan desde Logística para no omitir notificaciones ni Incentivos.
    @PatchMapping("/{id}")
    public ResponseEntity<DonacionDTO> actualizarDonacion(@PathVariable Long id, @RequestBody ActualizarDonacionDTO datosActualizacion) {
        Donacion donacion = donacionesService.actualizarDonacion(id, datosActualizacion);
        return ResponseEntity.ok(new DonacionDTO(donacion));
    }


    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarDonacion(@PathVariable Long id) {
        donacionesService.eliminarDonacionPorId(id);
        return ResponseEntity.noContent().build();
    }

    private List<DonacionDTO> aDTOs(List<Donacion> donaciones) {
        List<DonacionDTO> donacionDTOs = new ArrayList<>();
        for (Donacion donacion : donaciones) {
            donacionDTOs.add(new DonacionDTO(donacion));
        }
        return donacionDTOs;
    }

}
