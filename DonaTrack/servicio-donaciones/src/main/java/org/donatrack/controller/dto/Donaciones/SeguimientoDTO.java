package org.donatrack.controller.dto.Donaciones;

import java.time.LocalDateTime;

import org.donatrack.controller.dto.Nombres;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.TipoEstado;

/**
 * Lo que ve cualquiera con el código de seguimiento. No incluye datos de la persona donante.
 * El id va porque el front lo usa para consultar la entrega en Logística; sin el código ya no
 * alcanza para ver nada.
 */
public class SeguimientoDTO {
    private final Long id;
    private final String codigoSeguimiento;
    private final TipoEstado estado;
    private final String descripcion;
    private final String subcategoriaNombre;
    private final Long entidadId;
    private final String entidadNombre;
    private final int cantidadTotal;
    private final LocalDateTime fechaIngreso;

    public SeguimientoDTO(Donacion donacion) {
        this.id = donacion.getId();
        this.codigoSeguimiento = donacion.getCodigoSeguimiento();
        this.estado = donacion.getEstadoDonacion() != null ? donacion.getEstadoDonacion().getEstado() : null;
        this.descripcion = donacion.getDescripcion();
        this.subcategoriaNombre = donacion.getSubcategoria() != null ? donacion.getSubcategoria().getNombre() : null;
        // El front lo usa para que una entidad con sesión solo siga las donaciones que tiene asignadas.
        this.entidadId = donacion.getEntidadAEntregar() != null ? donacion.getEntidadAEntregar().getId() : null;
        this.entidadNombre = Nombres.deEntidad(donacion.getEntidadAEntregar());
        this.cantidadTotal = donacion.getItemBienes() != null ? donacion.getCantidadTotal() : 0;
        this.fechaIngreso = donacion.getFechaIngreso();
    }

    public Long getId() { return id; }
    public String getCodigoSeguimiento() { return codigoSeguimiento; }
    public TipoEstado getEstado() { return estado; }
    public String getDescripcion() { return descripcion; }
    public String getSubcategoriaNombre() { return subcategoriaNombre; }
    public Long getEntidadId() { return entidadId; }
    public String getEntidadNombre() { return entidadNombre; }
    public int getCantidadTotal() { return cantidadTotal; }
    public LocalDateTime getFechaIngreso() { return fechaIngreso; }
}
