package org.donatrack.integracion.dto;

import java.time.LocalDate;
import java.util.List;

public class RegistrarDonacionRequest {
    private String nombreUsuario;
    private String subcategoria;
    private List<String> bienes;
    private String organizacion;
    private LocalDate fechaIngreso;
    private List<ContactoNotificacion> contactos;
    private Long donacionId;
    private Integer cantidadUnidades;

    public RegistrarDonacionRequest() {
    }

    public RegistrarDonacionRequest(String subcategoria, List<String> bienes, String organizacion,
                                    LocalDate fechaIngreso) {
        this(subcategoria, bienes, organizacion, fechaIngreso, null);
    }

    public RegistrarDonacionRequest(String subcategoria, List<String> bienes, String organizacion,
                                    LocalDate fechaIngreso, List<ContactoNotificacion> contactos) {
        this(subcategoria, bienes, organizacion, fechaIngreso, contactos, null);
    }

    public RegistrarDonacionRequest(String subcategoria, List<String> bienes, String organizacion,
                                    LocalDate fechaIngreso, List<ContactoNotificacion> contactos, Long donacionId) {
        this(subcategoria, bienes, organizacion, fechaIngreso, contactos, donacionId, null);
    }

    public RegistrarDonacionRequest(String subcategoria, List<String> bienes, String organizacion,
                                    LocalDate fechaIngreso, List<ContactoNotificacion> contactos, Long donacionId,
                                    Integer cantidadUnidades) {
        this.subcategoria = subcategoria;
        this.bienes = bienes;
        this.organizacion = organizacion;
        this.fechaIngreso = fechaIngreso;
        this.contactos = contactos;
        this.donacionId = donacionId;
        this.cantidadUnidades = cantidadUnidades;
    }

    public String getSubcategoria() {
        return subcategoria;
    }

    public String getNombreUsuario() {
        return nombreUsuario;
    }

    public void setNombreUsuario(String nombreUsuario) {
        this.nombreUsuario = nombreUsuario;
    }

    public void setSubcategoria(String subcategoria) {
        this.subcategoria = subcategoria;
    }

    public List<String> getBienes() {
        return bienes;
    }

    public void setBienes(List<String> bienes) {
        this.bienes = bienes;
    }

    public String getOrganizacion() {
        return organizacion;
    }

    public void setOrganizacion(String organizacion) {
        this.organizacion = organizacion;
    }

    public LocalDate getFechaIngreso() {
        return fechaIngreso;
    }

    public void setFechaIngreso(LocalDate fechaIngreso) {
        this.fechaIngreso = fechaIngreso;
    }

    public List<ContactoNotificacion> getContactos() {
        return contactos;
    }

    public void setContactos(List<ContactoNotificacion> contactos) {
        this.contactos = contactos;
    }

    public Long getDonacionId() {
        return donacionId;
    }

    public void setDonacionId(Long donacionId) {
        this.donacionId = donacionId;
    }

    public Integer getCantidadUnidades() {
        return cantidadUnidades;
    }

    public void setCantidadUnidades(Integer cantidadUnidades) {
        this.cantidadUnidades = cantidadUnidades;
    }
}
