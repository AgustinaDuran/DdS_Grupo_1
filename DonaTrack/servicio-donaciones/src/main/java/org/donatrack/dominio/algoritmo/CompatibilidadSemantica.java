package org.donatrack.dominio.algoritmo;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.necesidades.Necesidad;
import org.springframework.stereotype.Component;

/**
 * Sugiere a las entidades con una necesidad activa de la misma subcategoría que la donación.
 * Primero las que más unidades tienen pendientes (las que más les falta).
 */
@Component
public class CompatibilidadSemantica implements AlgoritmoAsignacion {

    private static final int MAX_ENTIDADES = 10;

    @Override
    public String nombre() {
        return "COMPATIBILIDAD_SEMANTICA";
    }

    @Override
    public List<EntidadBeneficiaria> generarRanking(Donacion donacion, List<EntidadBeneficiaria> entidades) {
        Subcategoria subcategoriaDonacion = donacion.getSubcategoria();
        if (subcategoriaDonacion == null) {
            return List.of();
        }

        return entidades.stream()
                .filter(entidad -> !necesidadesCompatibles(entidad, subcategoriaDonacion).isEmpty())
                .sorted(Comparator.comparingInt(
                        (EntidadBeneficiaria entidad) -> cantidadPendiente(entidad, subcategoriaDonacion)
                ).reversed())
                .limit(MAX_ENTIDADES)
                .toList();
    }

    @Override
    public String motivo(Donacion donacion, EntidadBeneficiaria entidad) {
        Subcategoria subcategoria = donacion.getSubcategoria();
        if (subcategoria == null || necesidadesCompatibles(entidad, subcategoria).isEmpty()) {
            return null;
        }
        return "Necesita " + cantidadPendiente(entidad, subcategoria) + " de " + subcategoria.getNombre()
                + " (necesidad activa)";
    }

    /** Necesidades activas de la entidad cuya subcategoría es la de la donación. */
    private List<Necesidad> necesidadesCompatibles(EntidadBeneficiaria entidad, Subcategoria subcategoria) {
        if (entidad.getNecesidades() == null) {
            return List.of();
        }
        return entidad.getNecesidades().stream()
                .filter(necesidad -> Boolean.TRUE.equals(necesidad.isActiva()))
                .filter(necesidad -> mismaSubcategoria(necesidad.getSubcategoria(), subcategoria))
                .toList();
    }

    /** Unidades que todavía le faltan a la entidad de esa subcategoría, sumando sus necesidades activas. */
    private int cantidadPendiente(EntidadBeneficiaria entidad, Subcategoria subcategoria) {
        return necesidadesCompatibles(entidad, subcategoria).stream()
                .mapToInt(necesidad -> Math.max(
                        Objects.requireNonNullElse(necesidad.getCantidad(), 0) - necesidad.getCantidadSatisfecha(), 0))
                .sum();
    }

    /**
     * Subcategoria no define equals: se compara por id para no depender de que Hibernate devuelva
     * la misma instancia (por ejemplo, un proxy y la entidad real). Sin id, por identidad.
     */
    static boolean mismaSubcategoria(Subcategoria a, Subcategoria b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.getId() != null && b.getId() != null) {
            return a.getId().equals(b.getId());
        }
        return a == b;
    }
}
