package org.donatrack.dominio.necesidades;

import java.time.LocalDate;

import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.categoria.Subcategoria;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "necesidades_recurrentes")
public class NecesidadRecurrente extends Necesidad{

    @Embedded
    private Periodo periodoTiempo;

    @Column(name = "fecha_proxima_reactivacion")
    private LocalDate fechaProximaReactivacion;

    protected NecesidadRecurrente() {
    }

    public NecesidadRecurrente(EntidadBeneficiaria entidad, Subcategoria subcategoria, String descripcion, Integer cantidad, Boolean activa, Periodo periodo){
        this.entidad = entidad;
        this.subcategoria = subcategoria;
        this.descripcion = descripcion;
        this.cantidad = cantidad;
        this.activa = activa;
        this.periodoTiempo = periodo;
    }

    public Periodo getPeriodoTiempo(){
        return periodoTiempo;
    }

    public void setPeriodoTiempo(Periodo periodoTiempo){
        this.periodoTiempo = periodoTiempo;
    }

    @Override
    protected void alSaldarse(LocalDate fechaSaldada) {
        if (periodoTiempo == null) {
            throw new IllegalStateException("Una necesidad recurrente debe tener un período definido");
        }
        fechaProximaReactivacion = periodoTiempo.siguienteFecha(fechaSaldada);
    }

    public boolean evaluarPeriodo(LocalDate fechaActual) {
        if (activa || fechaProximaReactivacion == null || fechaActual.isBefore(fechaProximaReactivacion)) {
            return false;
        }
        activa = true;
        fechaProximaReactivacion = null;
        reiniciarCantidadSatisfecha();
        return true;
    }
}
