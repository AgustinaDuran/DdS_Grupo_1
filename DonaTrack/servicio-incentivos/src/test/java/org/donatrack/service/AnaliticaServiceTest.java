package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.donatrack.controller.dto.DonacionDTO;
import org.donatrack.model.DonacionRegistrada;
import org.donatrack.model.DonanteIncentivos;
import org.donatrack.repository.DonanteRepository;
import org.donatrack.repository.RankingRepository;
import org.junit.jupiter.api.Test;

class AnaliticaServiceTest {

    @Test
    void actualizaLaOrganizacionDeLaMismaDonacionSinDuplicarActividad() {
        DonanteRepository donantes = mock(DonanteRepository.class);
        DonanteIncentivos donante = new DonanteIncentivos("1", "Ana");
        donante.RegistrarActividad(new DonacionRegistrada(
                "ana", "alimentos", List.of("arroz"), null, LocalDate.of(2026, 6, 5), 42L));
        donante.RegistrarActividad(new DonacionRegistrada(
                "ana", "ropa", List.of("campera"), null, LocalDate.of(2026, 6, 6), 43L));
        when(donantes.findById("1")).thenReturn(Optional.of(donante));

        AnaliticaService service = new AnaliticaService(
                donantes, mock(RankingRepository.class), mock(AutomatizacionService.class));
        DonacionDTO primeraEntrega = donacionEntregada(42L, "Comedor Norte");
        DonacionDTO segundaEntrega = donacionEntregada(43L, "Escuela 12");

        service.RegistrarDonacionDeUsuario(1L, primeraEntrega);
        service.RegistrarDonacionDeUsuario(1L, segundaEntrega);
        service.RegistrarDonacionDeUsuario(1L, primeraEntrega);

        assertThat(donante.CalcularTotalDonaciones()).isEqualTo(2);
        assertThat(donante.CalcularOrganizacionesAyudadas()).isEqualTo(2);
        assertThat(donante.GetDonaciones().get(0).GetOrganizacion()).isEqualTo("Comedor Norte");
        assertThat(donante.GetInsigniasGanadas())
                .extracting(insignia -> insignia.GetNombre())
                .contains("Donaciones Exitosas - BRONCE");
    }

    @Test
    void separaLaActividadDeDonantesHomónimosPorSuId() {
        DonanteRepository donantes = mock(DonanteRepository.class);
        DonanteIncentivos primeraAna = new DonanteIncentivos("1", "Ana Pérez");
        DonanteIncentivos segundaAna = new DonanteIncentivos("2", "Ana Pérez");
        when(donantes.findById("1")).thenReturn(Optional.of(primeraAna));
        when(donantes.findById("2")).thenReturn(Optional.of(segundaAna));

        AnaliticaService service = new AnaliticaService(
                donantes, mock(RankingRepository.class), mock(AutomatizacionService.class));
        DonacionDTO primeraDonacion = donacion("Arroz", LocalDate.of(2026, 6, 5));
        DonacionDTO segundaDonacion = donacion("Ropa", LocalDate.of(2026, 6, 6));

        service.RegistrarDonacionDeUsuario(1L, primeraDonacion);
        service.RegistrarDonacionDeUsuario(2L, segundaDonacion);

        assertThat(primeraAna.GetDonaciones()).hasSize(1);
        assertThat(primeraAna.GetDonaciones().get(0).GetSubcategoria()).isEqualTo("Arroz");
        assertThat(segundaAna.GetDonaciones()).hasSize(1);
        assertThat(segundaAna.GetDonaciones().get(0).GetSubcategoria()).isEqualTo("Ropa");
        assertThat(primeraAna.GetNombreUsuario()).isEqualTo("Ana Pérez");
        assertThat(segundaAna.GetNombreUsuario()).isEqualTo("Ana Pérez");
    }

    private DonacionDTO donacion(String subcategoria, LocalDate fecha) {
        DonacionDTO dto = new DonacionDTO();
        dto.setNombreUsuario("Ana Pérez");
        dto.setSubcategoria(subcategoria);
        dto.setBienes(List.of(subcategoria));
        dto.setFechaIngreso(fecha);
        return dto;
    }

    private DonacionDTO donacionEntregada(Long id, String organizacion) {
        DonacionDTO dto = new DonacionDTO();
        dto.setDonacionId(id);
        dto.setOrganizacion(organizacion);
        return dto;
    }
}
