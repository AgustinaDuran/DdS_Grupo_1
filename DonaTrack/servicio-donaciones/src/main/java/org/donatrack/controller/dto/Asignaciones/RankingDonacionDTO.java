package org.donatrack.controller.dto.Asignaciones;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.donatrack.controller.dto.Nombres;
import org.donatrack.dominio.algoritmo.AlgoritmoAsignacion;
import org.donatrack.dominio.algoritmo.ResultadoAsignacion;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;

// Ranking completo de una donación, para el panel lateral del admin.
public record RankingDonacionDTO(
        Long donacionId,
        String descripcion,
        String subcategoriaNombre,
        int cantidadTotal,
        Ranking ranking) {

    public record Ranking(
            EstadoRanking estado,
            LocalDateTime fechaCalculo,
            boolean tieneCoincidencias,
            List<ListaRanking> listas) {
    }

    // tipo: ResultadoAsignacion.LISTA_COINCIDENCIAS o el nombre del algoritmo.
    public record ListaRanking(String tipo, List<Candidato> entidades) {
    }

    // motivo: por qué el algoritmo sugiere a la entidad; puede ser null.
    public record Candidato(int posicion, Long entidadId, String entidadNombre, String direccion, String motivo) {
    }

    public static RankingDonacionDTO de(Donacion donacion, ResultadoAsignacion resultado) {
        return de(donacion, resultado, List.of());
    }

    // resultado puede ser null: la donación todavía no tiene ranking.
    // algoritmos: los registrados. Cada uno tiene su lista aunque no haya sugerido ninguna entidad
    // (el ranking guardado solo tiene filas para las entidades sugeridas).
    public static RankingDonacionDTO de(Donacion donacion, ResultadoAsignacion resultado,
                                        List<AlgoritmoAsignacion> algoritmos) {
        return new RankingDonacionDTO(
                donacion.getId(),
                donacion.getDescripcion(),
                donacion.getSubcategoria() != null ? donacion.getSubcategoria().getNombre() : null,
                donacion.getCantidadTotal(),
                ranking(donacion, resultado, algoritmos == null ? List.of() : algoritmos));
    }

    // Con coincidencias se muestra solo esa lista (la consigna pide filtrar las entidades que
    // aparecen en ambos algoritmos). Sin coincidencias, una lista por algoritmo.
    private static Ranking ranking(Donacion donacion, ResultadoAsignacion resultado, List<AlgoritmoAsignacion> algoritmos) {
        if (resultado == null) {
            return new Ranking(EstadoRanking.PENDIENTE, null, false, List.of());
        }

        List<ListaRanking> listas = new ArrayList<>();
        if (resultado.tieneCoincidencias()) {
            listas.add(new ListaRanking(ResultadoAsignacion.LISTA_COINCIDENCIAS, candidatos(resultado.getCoincidencias(),
                    entidad -> motivoCombinado(donacion, entidad, algoritmos))));
        } else {
            // Orden alfabético por nombre de algoritmo, igual que getRankingsPorAlgoritmo.
            Map<String, List<EntidadBeneficiaria>> porAlgoritmo = new TreeMap<>();
            algoritmos.forEach(algoritmo -> porAlgoritmo.put(algoritmo.nombre(), List.of()));
            porAlgoritmo.putAll(resultado.getRankingsPorAlgoritmo());

            porAlgoritmo.forEach((nombre, entidades) -> {
                AlgoritmoAsignacion algoritmo = buscar(algoritmos, nombre);
                listas.add(new ListaRanking(nombre, candidatos(entidades,
                        entidad -> algoritmo != null ? algoritmo.motivo(donacion, entidad) : null)));
            });
        }

        return new Ranking(EstadoRanking.CALCULADO, resultado.getFechaCalculo(), resultado.tieneCoincidencias(), listas);
    }

    private static AlgoritmoAsignacion buscar(List<AlgoritmoAsignacion> algoritmos, String nombre) {
        return algoritmos.stream().filter(algoritmo -> algoritmo.nombre().equals(nombre)).findFirst().orElse(null);
    }

    private static String motivoCombinado(Donacion donacion, EntidadBeneficiaria entidad, List<AlgoritmoAsignacion> algoritmos) {
        String motivo = algoritmos.stream()
                .map(algoritmo -> algoritmo.motivo(donacion, entidad))
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" · "));
        return motivo.isEmpty() ? null : motivo;
    }

    private static List<Candidato> candidatos(List<EntidadBeneficiaria> entidades,
                                              Function<EntidadBeneficiaria, String> motivo) {
        List<Candidato> candidatos = new ArrayList<>();
        for (int i = 0; i < entidades.size(); i++) {
            EntidadBeneficiaria entidad = entidades.get(i);
            candidatos.add(new Candidato(i + 1, entidad.getId(), Nombres.deEntidad(entidad), entidad.getDireccion(),
                    motivo.apply(entidad)));
        }
        return candidatos;
    }
}
