package org.donatrack.dominio.necesidades;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.categoria.Subcategoria;
import java.time.LocalDate;

import jakarta.persistence.*;

@Entity
@Table(name = "necesidades")
@Inheritance(strategy = InheritanceType.JOINED)
public abstract class Necesidad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    protected Long id;

    @ManyToOne
    @JoinColumn(name = "entidad_id")
    protected EntidadBeneficiaria entidad;

    @ManyToOne
    @JoinColumn(name = "subcategoria_id")
    protected Subcategoria subcategoria;
    protected String descripcion;
    protected Integer cantidad;
    protected Boolean activa;
    @Column(name = "cantidad_satisfecha")
    protected Integer cantidadSatisfecha = 0;

    protected Necesidad() {
    }


    public Long getId(){
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public EntidadBeneficiaria getEntidad(){
        return entidad;
    }

    public String getDescripcion(){
        return descripcion;
    }

    public void setDescripcion(String descripcion){
        this.descripcion = descripcion;
    }

    public void setCantidad(Integer cantidad){
        this.cantidad = cantidad;
    }

    public void setActiva(Boolean activa){
        this.activa = activa;
    }

    public Integer getCantidad(){
        return cantidad;
    }

    public Integer getCantidadSatisfecha() {
        return cantidadSatisfecha != null ? cantidadSatisfecha : 0;
    }

    public Subcategoria getSubcategoria(){
        return subcategoria;
    }

    public void marcarComoSaldada(){
        this.activa = false;
    }

    public int registrarEntrega(int cantidadEntregada, LocalDate fechaEntrega) {
        if (cantidadEntregada < 0) {
            throw new IllegalArgumentException("La cantidad entregada no puede ser negativa");
        }
        if (!Boolean.TRUE.equals(activa) || cantidad == null || cantidad <= 0 || cantidadEntregada == 0) {
            return cantidadEntregada;
        }

        int recibida = cantidadSatisfecha != null ? cantidadSatisfecha : 0;
        int pendiente = Math.max(cantidad - recibida, 0);
        int aplicada = Math.min(cantidadEntregada, pendiente);
        cantidadSatisfecha = recibida + aplicada;

        if (cantidadSatisfecha >= cantidad) {
            marcarComoSaldada();
            alSaldarse(fechaEntrega);
        }
        return cantidadEntregada - aplicada;
    }

    protected void alSaldarse(LocalDate fechaSaldada) {
    }

    protected void reiniciarCantidadSatisfecha() {
        cantidadSatisfecha = 0;
    }

    public Boolean isActiva(){
        return activa;
    }

}
