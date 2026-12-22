package org.donatrack.service;

import org.donatrack.model.DonanteIncentivos;
import org.donatrack.model.PuestoRanking;
import org.donatrack.model.RankingMensual;
import org.donatrack.repository.DonanteRepository;
import org.donatrack.repository.RankingRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RankingHomonymTest {

    @Test
    void calculaElRankingPorIdentificadorAunqueLosDonantesTenganElMismoNombre() {
        YearMonth periodo = YearMonth.of(2026, 6);
        DonanteIncentivos primeraAna = mock(DonanteIncentivos.class);
        DonanteIncentivos segundaAna = mock(DonanteIncentivos.class);
        when(primeraAna.GetIdentificador()).thenReturn("1");
        when(segundaAna.GetIdentificador()).thenReturn("2");
        when(primeraAna.GetNombreUsuario()).thenReturn("Ana Pérez");
        when(segundaAna.GetNombreUsuario()).thenReturn("Ana Pérez");
        when(primeraAna.CalcularMisionesCumplidasEn(periodo)).thenReturn(1);
        when(segundaAna.CalcularMisionesCumplidasEn(periodo)).thenReturn(2);

        DonanteRepository donantes = mock(DonanteRepository.class);
        when(donantes.findAll()).thenReturn(List.of(primeraAna, segundaAna));
        RankingRepository rankings = mock(RankingRepository.class);
        when(rankings.save(any(RankingMensual.class)))
                .thenAnswer(invocacion -> invocacion.getArgument(0));
        RankingProgramadoService service = new RankingProgramadoService(donantes, rankings);

        service.GenerarRankingDe(periodo);

        ArgumentCaptor<RankingMensual> captor = ArgumentCaptor.forClass(RankingMensual.class);
        verify(rankings).save(captor.capture());
        List<PuestoRanking> podio = captor.getValue().GetPodio();
        assertThat(podio).extracting(PuestoRanking::GetMisionesCumplidasEnElMes)
                .containsExactly(2, 1);
    }
}
