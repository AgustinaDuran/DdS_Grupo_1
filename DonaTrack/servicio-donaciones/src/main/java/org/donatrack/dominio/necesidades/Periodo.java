package org.donatrack.dominio.necesidades;

import java.time.LocalDate;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Embeddable
public class Periodo {

    @Enumerated(EnumType.STRING)
    private TipoPeriodo tipoPeriodo;
    private Integer frecuencia;

    public Periodo() {
    }

    public Periodo(TipoPeriodo tipoPeriodo, Integer frecuencia) {
        if (tipoPeriodo == null || frecuencia == null || frecuencia <= 0) {
            throw new IllegalArgumentException("El tipo y la frecuencia del período deben ser válidos");
        }
        this.tipoPeriodo = tipoPeriodo;
        this.frecuencia = frecuencia;
    }

    public TipoPeriodo getTipoPeriodo() {
        return this.tipoPeriodo;
    }

    public Integer getFrecuencia() {
        return this.frecuencia;
    }

    public LocalDate siguienteFecha(LocalDate fechaBase) {
        if (tipoPeriodo == null || frecuencia == null || frecuencia <= 0) {
            throw new IllegalStateException("El período recurrente no tiene una frecuencia válida");
        }
        return switch (tipoPeriodo) {
            case DIA -> fechaBase.plusDays(frecuencia);
            case SEMANA -> fechaBase.plusWeeks(frecuencia);
            case MES -> fechaBase.plusMonths(frecuencia);
            case ANIO -> fechaBase.plusYears(frecuencia);
        };
    }
}
