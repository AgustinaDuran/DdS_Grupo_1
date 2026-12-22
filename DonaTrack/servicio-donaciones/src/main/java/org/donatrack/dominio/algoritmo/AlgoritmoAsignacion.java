package org.donatrack.dominio.algoritmo;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.donacion.Donacion;

import java.util.List;

public interface AlgoritmoAsignacion {

    List<EntidadBeneficiaria> generarRanking(Donacion donacion, List<EntidadBeneficiaria> entidades);

    String nombre();

    /**
     * Por qué el algoritmo sugiere a la entidad para esta donación, en lenguaje humano. Se muestra
     * junto a cada candidato del ranking; null si el algoritmo no lo informa.
     */
    default String motivo(Donacion donacion, EntidadBeneficiaria entidad) {
        return null;
    }
}
