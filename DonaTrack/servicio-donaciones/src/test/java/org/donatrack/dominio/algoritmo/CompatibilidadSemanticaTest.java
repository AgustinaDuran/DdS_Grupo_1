package org.donatrack.dominio.algoritmo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.donatrack.dominio.categoria.Categoria;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.donatrack.dominio.necesidades.NecesidadExtraordinaria;
import org.junit.jupiter.api.Test;

class CompatibilidadSemanticaTest {

    private final Categoria alimentos = new Categoria("Alimentos");
    private final CompatibilidadSemantica algoritmo = new CompatibilidadSemantica();

    @Test
    void comparaLaSubcategoriaPorIdAunqueSeanInstanciasDistintas() {
        Donacion donacion = new Donacion(null, null, subcategoria(3L, "Leche"));
        EntidadBeneficiaria comedor = entidad(1L);
        necesidad(comedor, subcategoria(3L, "Leche"), 10, true);

        assertThat(algoritmo.generarRanking(donacion, List.of(comedor))).containsExactly(comedor);
        assertThat(algoritmo.motivo(donacion, comedor)).isEqualTo("Necesita 10 de Leche (necesidad activa)");
    }

    @Test
    void ignoraNecesidadesInactivasConActivaNulaYDeOtraSubcategoria() {
        Donacion donacion = new Donacion(null, null, subcategoria(3L, "Leche"));
        EntidadBeneficiaria inactiva = entidad(1L);
        necesidad(inactiva, subcategoria(3L, "Leche"), 10, false);
        EntidadBeneficiaria sinEstado = entidad(2L);
        necesidad(sinEstado, subcategoria(3L, "Leche"), 10, null);
        EntidadBeneficiaria otra = entidad(3L);
        necesidad(otra, subcategoria(4L, "Arroz"), 10, true);

        assertThat(algoritmo.generarRanking(donacion, List.of(inactiva, sinEstado, otra))).isEmpty();
        assertThat(algoritmo.motivo(donacion, otra)).isNull();
    }

    @Test
    void ordenaPorCantidadPendiente() {
        Subcategoria leche = subcategoria(3L, "Leche");
        Donacion donacion = new Donacion(null, null, leche);
        EntidadBeneficiaria poco = entidad(1L);
        necesidad(poco, leche, 5, true);
        EntidadBeneficiaria mucho = entidad(2L);
        necesidad(mucho, leche, 40, true);

        assertThat(algoritmo.generarRanking(donacion, List.of(poco, mucho))).containsExactly(mucho, poco);
    }

    @Test
    void donacionSinSubcategoriaNoSugiereEntidades() {
        EntidadBeneficiaria comedor = entidad(1L);
        necesidad(comedor, subcategoria(3L, "Leche"), 10, true);

        assertThat(algoritmo.generarRanking(new Donacion(null, null, null), List.of(comedor))).isEmpty();
    }

    private Subcategoria subcategoria(Long id, String nombre) {
        Subcategoria subcategoria = new Subcategoria(nombre, alimentos);
        subcategoria.setId(id);
        return subcategoria;
    }

    private static EntidadBeneficiaria entidad(Long id) {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(TipoEntidadBeneficiaria.COMEDOR, "Calle " + id, null);
        entidad.setId(id);
        return entidad;
    }

    private static void necesidad(EntidadBeneficiaria entidad, Subcategoria subcategoria, int cantidad, Boolean activa) {
        entidad.registrarNecesidad(new NecesidadExtraordinaria(entidad, subcategoria, "Necesidad", cantidad, activa, "Motivo"));
    }
}
