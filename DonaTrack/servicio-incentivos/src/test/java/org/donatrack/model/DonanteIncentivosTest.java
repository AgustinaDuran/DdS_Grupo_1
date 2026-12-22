package org.donatrack.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

class DonanteIncentivosTest {

    @Test
    void registraDonacionesYCalculaMetricas() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        donante.RegistrarActividad(donacion("ana", "arroz", 3, "Comedor", LocalDate.of(2026, 1, 10)));
        donante.RegistrarActividad(donacion("ana", "fideos", 2, "Escuela", LocalDate.of(2026, 2, 10)));

        assertThat(donante.CalcularTotalDonaciones()).isEqualTo(2);
        assertThat(donante.CalcularSubcategoriasDistintas()).isEqualTo(2);
        assertThat(donante.CalcularOrganizacionesAyudadas()).isEqualTo(2);
        assertThat(donante.CalcularImpactoAcumulado()).isEqualTo(5);
        assertThat(donante.ObtenerEvolucionDonacionesPorPeriodo(
                java.time.YearMonth.of(2026, 1), java.time.YearMonth.of(2026, 2)))
                .containsExactly(3, 2);
    }

    @Test
    void noCuentaOrganizacionesNulasYCuentaUnaSolaVezCadaOrganizacion() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        donante.RegistrarActividad(donacion("ana", "arroz", 1, null, LocalDate.of(2026, 1, 10)));
        donante.RegistrarActividad(donacion("ana", "fideos", 1, "Comedor Norte", LocalDate.of(2026, 1, 11)));
        donante.RegistrarActividad(donacion("ana", "aceite", 1, "Comedor Norte", LocalDate.of(2026, 1, 12)));
        donante.RegistrarActividad(donacion("ana", "leche", 1, "Escuela 12", LocalDate.of(2026, 1, 13)));

        assertThat(donante.CalcularOrganizacionesAyudadas()).isEqualTo(2);
    }

    @Test
    void calculaRachaSinContarDosDonacionesDelMismoMesDosVeces() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        YearMonth mesActual = YearMonth.now();
        donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor", mesActual.minusMonths(2).atDay(3)));
        donante.RegistrarActividad(donacion("ana", "fideos", 1, "Comedor", mesActual.minusMonths(2).atDay(20)));
        donante.RegistrarActividad(donacion("ana", "aceite", 1, "Comedor", mesActual.minusMonths(1).atDay(5)));
        donante.RegistrarActividad(donacion("ana", "leche", 1, "Comedor", mesActual.atDay(5)));

        assertThat(donante.CalcularRachaActual()).isEqualTo(3);
        assertThat(donante.GetCategoriaActual().GetMisionesDelNivel().get(0)
                .GetProgresoActual(donante)).isEqualTo(3);
    }

    @Test
    void reiniciaLaRachaEnElPrimerMesSinDonaciones() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        YearMonth mesActual = YearMonth.now();
        donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor",
                mesActual.minusMonths(2).atDay(3)));
        donante.RegistrarActividad(donacion("ana", "fideos", 1, "Comedor",
                mesActual.minusMonths(1).atDay(3)));

        assertThat(donante.CalcularRachaActual()).isZero();
        MisionRacha misionRacha = (MisionRacha) new Colaborador().GetMisionesDelNivel().get(0);
        assertThat(misionRacha.GetProgresoActual(donante)).isZero();
    }

    @Test
    void completarMisionOtorgaInsignia() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        YearMonth mesActual = YearMonth.now();
        donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor",
                mesActual.minusMonths(2).atDay(3)));
        donante.RegistrarActividad(donacion("ana", "fideos", 1, "Comedor",
                mesActual.minusMonths(1).atDay(3)));
        ResultadoActividad resultado = donante.RegistrarActividad(
                donacionConUnidades(2, mesActual.atDay(3)));

        assertThat(resultado.GetMisionesCumplidas()).hasSize(3);
        assertThat(donante.GetInsigniasGanadas()).hasSize(3);
    }

    @Test
    void habilDonadorEvaluaLasUnidadesDeUnaDonacionNoElAcumuladoHistorico() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        MisionHabilDonador mision = (MisionHabilDonador) new Colaborador().GetMisionesDelNivel().get(2);
        donante.RegistrarActividad(donacionConUnidades(1, LocalDate.of(2026, 1, 3)));
        donante.RegistrarActividad(donacionConUnidades(1, LocalDate.of(2026, 2, 3)));

        assertThat(donante.CalcularImpactoAcumulado()).isEqualTo(2);
        assertThat(mision.GetProgresoActual(donante)).isEqualTo(1);
        assertThat(mision.EstaCumplidaPor(donante)).isFalse();

        donante.RegistrarActividad(donacionConUnidades(2, LocalDate.of(2026, 3, 3)));

        assertThat(mision.GetProgresoActual(donante)).isEqualTo(2);
        assertThat(mision.EstaCumplidaPor(donante)).isTrue();
    }

    @Test
    void progresoDeCompletitudCuentaSubcategoriasUnicas() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor", LocalDate.of(2026, 1, 3)));
        donante.RegistrarActividad(donacion("ana", "fideos", 1, "Comedor", LocalDate.of(2026, 1, 4)));
        donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor", LocalDate.of(2026, 1, 5)));

        MisionCompletitud mision = (MisionCompletitud) new Colaborador().GetMisionesDelNivel().get(1);

        assertThat(mision.GetProgresoActual(donante)).isEqualTo(2);
        assertThat(mision.EstaCumplidaPor(donante)).isFalse();
    }

    @Test
    void cuentaMisionDeNivelSuperiorAunqueNoSeHayanCompletadoLasDelNivelActual() {
        DonanteIncentivos donante = new DonanteIncentivos("ana");
        for (int mes = 1; mes <= 12; mes++) {
            donante.RegistrarActividad(donacion("ana", "arroz", 1, "Comedor",
                    YearMonth.of(2026, mes).atDay(1)));
        }

        assertThat(donante.CalcularMisionesCumplidasEn(YearMonth.of(2026, 12))).isEqualTo(1);
    }

    private DonacionRegistrada donacion(String usuario, String subcategoria, int cantidad,
            String organizacion, LocalDate fecha) {
        return new DonacionRegistrada(usuario, subcategoria,
                java.util.stream.IntStream.range(0, cantidad)
                        .mapToObj(indice -> "bien-" + indice).toList(),
                organizacion, fecha);
    }

    private DonacionRegistrada donacionConUnidades(int cantidadUnidades, LocalDate fecha) {
        return new DonacionRegistrada("ana", "alimentos", List.of("arroz"), "Comedor",
                fecha, null, cantidadUnidades);
    }
}