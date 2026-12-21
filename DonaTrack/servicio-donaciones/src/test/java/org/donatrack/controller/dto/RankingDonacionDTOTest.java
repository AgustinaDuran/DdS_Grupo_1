package org.donatrack.controller.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.donatrack.controller.dto.Asignaciones.RankingDonacionDTO;
import org.donatrack.dominio.algoritmo.AlgoritmoAsignacion;
import org.donatrack.dominio.algoritmo.ResultadoAsignacion;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.junit.jupiter.api.Test;

class RankingDonacionDTOTest {

    private final EntidadBeneficiaria a = entidad(1L);

    @Test
    void unAlgoritmoSinSugerenciasIgualTieneSuListaVacia() {
        Donacion donacion = new Donacion(null, new ArrayList<>());
        Map<String, List<EntidadBeneficiaria>> rankings = new LinkedHashMap<>();
        rankings.put("COMPATIBILIDAD_SEMANTICA", List.of());
        rankings.put("PRIORIDAD_SUBATENDIDOS", List.of(a));
        ResultadoAsignacion resultado = new ResultadoAsignacion(donacion, rankings, List.of());

        RankingDonacionDTO dto = RankingDonacionDTO.de(donacion, resultado,
                List.of(algoritmo("PRIORIDAD_SUBATENDIDOS", "Pocas donaciones"), algoritmo("COMPATIBILIDAD_SEMANTICA", null)));

        assertThat(dto.ranking().listas()).extracting(RankingDonacionDTO.ListaRanking::tipo)
                .containsExactly("COMPATIBILIDAD_SEMANTICA", "PRIORIDAD_SUBATENDIDOS");
        assertThat(dto.ranking().listas().get(0).entidades()).isEmpty();
        assertThat(dto.ranking().listas().get(1).entidades())
                .extracting(RankingDonacionDTO.Candidato::motivo).containsExactly("Pocas donaciones");
    }

    @Test
    void enLasCoincidenciasSeCombinanLosMotivos() {
        Donacion donacion = new Donacion(null, new ArrayList<>());
        Map<String, List<EntidadBeneficiaria>> rankings = new LinkedHashMap<>();
        rankings.put("ALGO_1", List.of(a));
        rankings.put("ALGO_2", List.of(a));
        ResultadoAsignacion resultado = new ResultadoAsignacion(donacion, rankings, List.of(a));

        RankingDonacionDTO dto = RankingDonacionDTO.de(donacion, resultado,
                List.of(algoritmo("ALGO_1", "Uno"), algoritmo("ALGO_2", "Dos")));

        assertThat(dto.ranking().listas()).hasSize(1);
        assertThat(dto.ranking().listas().get(0).tipo()).isEqualTo(ResultadoAsignacion.LISTA_COINCIDENCIAS);
        assertThat(dto.ranking().listas().get(0).entidades().get(0).motivo()).isEqualTo("Uno · Dos");
    }

    private static AlgoritmoAsignacion algoritmo(String nombre, String motivo) {
        return new AlgoritmoAsignacion() {
            @Override
            public List<EntidadBeneficiaria> generarRanking(Donacion donacion, List<EntidadBeneficiaria> entidades) {
                return List.of();
            }

            @Override
            public String nombre() {
                return nombre;
            }

            @Override
            public String motivo(Donacion donacion, EntidadBeneficiaria entidad) {
                return motivo;
            }
        };
    }

    private static EntidadBeneficiaria entidad(Long id) {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(TipoEntidadBeneficiaria.COMEDOR, "Calle " + id, null);
        entidad.setId(id);
        return entidad;
    }
}
