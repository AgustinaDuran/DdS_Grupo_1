package org.donatrack.dominio.algoritmo;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.EstadoDonacion;
import org.donatrack.dominio.donacion.EstadoEntregada;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.springframework.stereotype.Component;

@Component
public class PrioridadSubatendidos implements AlgoritmoAsignacion {

    private static final int MESES_TRIMESTRE = 3;

    @Override
    public String nombre(){
        return "PRIORIDAD_SUBATENDIDOS";
    }

    @Override
    public List<EntidadBeneficiaria> generarRanking(Donacion donacion, List<EntidadBeneficiaria> entidades) {
        LocalDateTime limiteTrimestre = limiteTrimestre();

        return entidades.stream()
                .sorted(Comparator.comparingInt(entidad -> contarDonacionesEnTrimestre(entidad, limiteTrimestre)))
                .limit(10)   // la consigna pide hasta 10 entidades
                .toList();
    }

    @Override
    public String motivo(Donacion donacion, EntidadBeneficiaria entidad) {
        int recibidas = contarDonacionesEnTrimestre(entidad, limiteTrimestre());
        return switch (recibidas) {
            case 0 -> "No recibió donaciones en el último trimestre";
            case 1 -> "Recibió 1 donación en el último trimestre";
            default -> "Recibió " + recibidas + " donaciones en el último trimestre";
        };
    }

    private static LocalDateTime limiteTrimestre() {
        return LocalDateTime.now().minusMonths(MESES_TRIMESTRE);
    }

    private int contarDonacionesEnTrimestre(EntidadBeneficiaria entidad, LocalDateTime limite) {
        if (entidad.getDonacionesRecibidas() == null) {
            return 0;
        }
        int contador = 0;

        for (Donacion donacion : entidad.getDonacionesRecibidas()) {
            EstadoDonacion estado = donacion.getEstadoDonacion();

            if (estado instanceof EstadoEntregada) {
                LocalDateTime fechaEntrega = estado.getDate();

                if (fechaEntrega != null && fechaEntrega.isAfter(limite)) {
                    contador++;
                }
            }
        }

        return contador;
    }
}
