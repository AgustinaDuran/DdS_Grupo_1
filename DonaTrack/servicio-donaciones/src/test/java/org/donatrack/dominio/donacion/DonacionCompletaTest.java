package org.donatrack.dominio.donacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.donatrack.dominio.bien.Bien;
import org.donatrack.dominio.bien.BienEstado;
import org.donatrack.dominio.bien.BienMediblePerecedero;
import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.bien.TipoUnidad;
import org.donatrack.dominio.categoria.Categoria;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.usuario.organizacion.Organizacion;
import org.junit.jupiter.api.Test;

class DonacionCompletaTest {

    @Test
    void segmentaPorSubcategoriaYConservaLasCantidades() {
        Donante donante = new DonantePrueba();
        Subcategoria alimentos = new Subcategoria("Alimentos", new Categoria("Comestibles"));
        Subcategoria abrigo = new Subcategoria("Abrigo", new Categoria("Vestimenta"));

        ItemBien arroz = new ItemBien(new BienPrueba("Arroz", alimentos), 10);
        ItemBien fideos = new ItemBien(new BienPrueba("Fideos", alimentos), 5);
        ItemBien campera = new ItemBien(new BienPrueba("Campera", abrigo), 2);

        DonacionCompleta original = new DonacionCompleta(
                donante, List.of(arroz, fideos, campera), "Donacion de prueba");

        List<Donacion> segmentadas = original.segmentarDonacion();

        assertThat(segmentadas).hasSize(2);
        assertThat(segmentadas).allMatch(donacion -> donacion.getDonante() == donante);
        assertThat(segmentadas)
                .extracting(Donacion::getCantidadTotal)
                .containsExactlyInAnyOrder(15, 2);
        assertThat(segmentadas)
                .extracting(Donacion::getSubcategoria)
                .containsExactlyInAnyOrder(alimentos, abrigo);
        assertThat(segmentadas).allSatisfy(donacion -> {
            assertThat(donacion.getHistorialEstados()).containsExactly(donacion.getEstadoDonacion());
            assertThat(donacion.getEstadoDonacion().getDate()).isNotNull();
        });
    }

    @Test
    void segmentaPorSubcategoriaVencimientoYEstadoDeUso() {
        Donante donante = new DonantePrueba();
        Subcategoria subcategoria = new Subcategoria("Bienes", new Categoria("General"));
        LocalDate vencimientoJunio = LocalDate.of(2027, 6, 1);
        LocalDate vencimientoJulio = LocalDate.of(2027, 7, 1);

        ItemBien perecederoJunio1 = new ItemBien(
                new BienMediblePerecedero("Lote A", "", subcategoria, TipoUnidad.UNIDAD, 1f, vencimientoJunio), 2);
        ItemBien perecederoJunio2 = new ItemBien(
                new BienMediblePerecedero("Lote B", "", subcategoria, TipoUnidad.UNIDAD, 1f, vencimientoJunio), 3);
        ItemBien perecederoJulio = new ItemBien(
                new BienMediblePerecedero("Lote C", "", subcategoria, TipoUnidad.UNIDAD, 1f, vencimientoJulio), 4);
        ItemBien nuevo1 = new ItemBien(new BienEstado("Silla A", "", subcategoria, false), 1);
        ItemBien nuevo2 = new ItemBien(new BienEstado("Silla B", "", subcategoria, false), 2);
        ItemBien usado = new ItemBien(new BienEstado("Silla C", "", subcategoria, true), 1);

        DonacionCompleta original = new DonacionCompleta(
                donante,
                List.of(perecederoJunio1, perecederoJunio2, perecederoJulio, nuevo1, nuevo2, usado),
                "Donacion de prueba");

        List<Donacion> segmentadas = original.segmentarDonacion();

        assertThat(segmentadas).hasSize(4);
        assertThat(segmentadas)
                .filteredOn(d -> d.getItemBienes().stream()
                        .allMatch(item -> item.getBien() instanceof BienMediblePerecedero))
                .hasSize(2)
                .anySatisfy(d -> {
                    assertThat(d.getCantidadTotal()).isEqualTo(5);
                    assertThat(((BienMediblePerecedero) d.getItemBienes().get(0).getBien())
                            .getFechaVencimiento()).isEqualTo(vencimientoJunio);
                });
        assertThat(segmentadas)
                .filteredOn(d -> d.getItemBienes().stream()
                        .allMatch(item -> item.getBien() instanceof BienEstado))
                .hasSize(2)
                .anySatisfy(d -> {
                    assertThat(d.getCantidadTotal()).isEqualTo(3);
                    assertThat(((BienEstado) d.getItemBienes().get(0).getBien()).getEstadoUso()).isFalse();
                });
    }

    private static class BienPrueba extends Bien {
        BienPrueba(String nombre, Subcategoria subcategoria) {
            super(nombre, nombre, subcategoria);
        }
    }

    private static class DonantePrueba extends Donante {
        DonantePrueba() {
            super(new Organizacion("Organizacion de prueba", "30-00000000-0"));
        }
    }
}