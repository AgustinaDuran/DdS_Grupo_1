package org.donatrack.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.donatrack.controller.dto.*;
import org.donatrack.controller.exception.*;
import org.donatrack.integracion.NotificacionesClient;
import org.donatrack.integracion.dto.NotificacionRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.donatrack.model.*;
import org.donatrack.repository.DonanteRepository;
import org.donatrack.repository.RankingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.*;
import java.util.*;

@Service
public class AnaliticaService {

    private static final Logger log = LoggerFactory.getLogger(AnaliticaService.class);
    private final DonanteRepository donanteRepository;
    private final RankingRepository rankingRepository;
    private final AutomatizacionService automatizacionService;
    private final NotificacionesClient notificacionesClient;
    private final MeterRegistry meterRegistry;

    // Sin notificaciones ni métricas reales (registro en memoria): lo usan los tests.
    public AnaliticaService(DonanteRepository donanteRepository, RankingRepository rankingRepository, AutomatizacionService automatizacionService) {
        this(donanteRepository, rankingRepository, automatizacionService, null, new SimpleMeterRegistry());
    }

    @Autowired
    public AnaliticaService(DonanteRepository donanteRepository, RankingRepository rankingRepository,
                            AutomatizacionService automatizacionService, NotificacionesClient notificacionesClient,
                            MeterRegistry meterRegistry) {
        this.donanteRepository = donanteRepository;
        this.rankingRepository = rankingRepository;
        this.automatizacionService = automatizacionService;
        this.notificacionesClient = notificacionesClient;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public void RegistrarDonacionDeUsuario(Long donanteId, DonacionDTO donacionDto) {
        String identificador = donanteId.toString();
        String nombreRecibido = donacionDto.getNombreUsuario();
        DonanteIncentivos donante = donanteRepository.findById(identificador)
                .orElseGet(() -> new DonanteIncentivos(identificador,
                        nombreRecibido == null || nombreRecibido.isBlank() ? identificador : nombreRecibido));

        if (nombreRecibido != null && !nombreRecibido.isBlank()) {
            donante.SetNombreUsuario(nombreRecibido);
        }
        String nombreUsuario = donante.GetNombreUsuario();
        donacionDto.setNombreUsuario(donante.GetNombreUsuario());

        if (donacionDto.getDonacionId() != null) {
            DonacionRegistrada existente = donante.GetDonaciones().stream()
                    .filter(donacion -> donacionDto.getDonacionId().equals(donacion.GetDonacionId()))
                    .findFirst()
                    .orElse(null);
            if (existente != null) {
                if (donacionDto.getOrganizacion() == null || donacionDto.getOrganizacion().isBlank()) {
                    return;
                }
                int rachaAntes = donante.CalcularRachaActual();
                ResultadoActividad resultado = donante.ActualizarOrganizacionDonacion(
                        donacionDto.getDonacionId(), donacionDto.getOrganizacion());
                int rachaDespues = donante.CalcularRachaActual();
                donanteRepository.save(donante);
                procesarResultadoActividad(nombreUsuario, donacionDto, donante, resultado, rachaAntes, rachaDespues);
                return;
            }
        }

        // Se guarda antes de registrar la actividad para detectar la pérdida de la racha (Entrega 3, punto 6).
        int rachaAntes = donante.CalcularRachaActual();
        ResultadoActividad resultado = donante.RegistrarActividad(donacionDto.toDominio());
        int rachaDespues = donante.CalcularRachaActual();

        donanteRepository.save(donante);

        procesarResultadoActividad(nombreUsuario, donacionDto, donante, resultado, rachaAntes, rachaDespues);
    }

    private void procesarResultadoActividad(String nombreUsuario, DonacionDTO donacionDto,
                                            DonanteIncentivos donante, ResultadoActividad resultado,
                                            int rachaAntes, int rachaDespues) {
        log.info("Actividad registrada: usuario={}, categoría={}, racha={} meses, misiones cumplidas={}",
                nombreUsuario, donante.GetNombreCategoriaActual(), rachaDespues, resultado.GetMisionesCumplidas().size());
        if (rachaAntes > 0 && rachaDespues < rachaAntes) {
            log.info("Racha de {} reiniciada ({} -> {} meses)", nombreUsuario, rachaAntes, rachaDespues);
        }

        for (Mision mision : resultado.GetMisionesCumplidas()) {
            // Tag = clase de la misión (MisionRacha, MisionHabilDonador, ...): conjunto fijo y chico.
            meterRegistry.counter("donatrack.misiones.completadas",
                    "tipo_mision", mision.getClass().getSimpleName()).increment();
            automatizacionService.NotificarInsigniaGanada(
                donante.GetNombreUsuario(), mision.GetDescripcion(), mision.GetInsigniaOtorgada());
            notificarDonante(donacionDto,
                    "¡Felicitaciones! Cumpliste la misión: " + mision.GetDescripcion() + ".");
            
            log.info("Mision {} cumplida por {} -> insignia {}", mision.getClass().getSimpleName(), donante.GetNombreUsuario(), mision.GetInsigniaOtorgada()); // Verificar notificación de misiones cumplidas
        }

        if (resultado.GetNuevaCategoria() != null) {
            meterRegistry.counter("donatrack.categorias.ascensos",
                    "categoria", resultado.GetNuevaCategoria()).increment();
            automatizacionService.NotificarSubidaDeCategoria(donante.GetNombreUsuario(), resultado.GetNuevaCategoria());
            notificarDonante(donacionDto,
                    "¡Felicitaciones! Subiste a la categoría " + resultado.GetNuevaCategoria() + ".");
            log.info("El usuario {} subio a la categoria {}", donante.GetNombreUsuario(), resultado.GetNuevaCategoria()); // Verificar que funcione el cambio de categoría de donantes
        }
    }

    private void notificarDonante(DonacionDTO donacionDto, String mensaje) {
        if (notificacionesClient == null) {
            return;
        }
        notificacionesClient.enviar(new NotificacionRequest(
                null,
                donacionDto.getNombreUsuario(),
                mensaje,
                donacionDto.getContactos()));
    }

    @Transactional(readOnly = true)
    public PerfilAnaliticoDTO ObtenerEstadisticasGenerales(Long donanteId) {
        DonanteIncentivos donante = donanteOInicial(donanteId);

        Integer posicionRanking = CalcularPosicionRanking(donanteId);

        return new PerfilAnaliticoDTO(
                donante.GetNombreUsuario(),
                donante.GetNombreCategoriaActual(),
                donante.GetDonaciones().stream().map(DonacionDTO::desde).toList(),
                donante.ObtenerEvolucionDonacionesPorPeriodo(donante.GetMesPrimeraDonacion(), YearMonth.now()),
                donante.ObtenerComparacionMensual(YearMonth.now(), YearMonth.now().minusMonths(1)), 
                donante.CalcularOrganizacionesAyudadas(),
                donante.CalcularImpactoAcumulado(),
                posicionRanking
        );
    }

    @Transactional(readOnly = true)
    public List<MisionProgresoDTO> ObtenerProgresoMisiones(Long donanteId) {
        DonanteIncentivos donante = donanteOInicial(donanteId);

        List<MisionProgresoDTO> progresoList = new ArrayList<>();
        
        for (Mision mision : donante.GetCategoriaActual().GetMisionesDelNivel()) {
            progresoList.add(new MisionProgresoDTO(
                    mision.GetDescripcion(),
                    mision.GetProgresoActual(donante),
                    mision.GetObjetivoAsignado(),
                    mision.GetDistanciaRestante(donante),
                    mision.GetInsigniaOtorgada().GetNombre()
            ));
        }
        return progresoList;
    }

    @Transactional(readOnly = true)
    public List<InsigniaDTO> ObtenerInsignias(Long donanteId) {
        DonanteIncentivos donante = donanteOInicial(donanteId);

        List<InsigniaDTO> dtos = new ArrayList<>();
        for (Insignia insignia : donante.GetInsigniasGanadas()) {
            dtos.add(new InsigniaDTO(insignia.GetNombre(),insignia.GetImagen()));
        }
        return dtos;
    }

    /**
     * Incentivos recién guarda a un donante cuando Donaciones le informa su primera donación. Hasta entonces
     * (por ejemplo, alguien que acaba de registrarse con Google) no es un "donante inexistente" sino uno sin
     * actividad: se responde con su estado inicial (categoría de entrada, misiones en 0, sin insignias) armado
     * en memoria. No se persiste: estos métodos son de solo lectura.
     */
    private DonanteIncentivos donanteOInicial(Long donanteId) {
        String identificador = donanteId.toString();
        return donanteRepository.findById(identificador)
                .orElseGet(() -> new DonanteIncentivos(identificador, identificador));
    }

    private Integer CalcularPosicionRanking(Long donanteId) {
        String identificador = donanteId.toString();
        if (!donanteRepository.existsById(identificador)) {
            return 0;
        }
    
        Long personasAdelante = donanteRepository.countDonantesConMasDonaciones(identificador);
        return personasAdelante.intValue() + 1;
    }

    @Transactional(readOnly = true)
    public PodioMensualDTO ObtenerPodioDestacadoDelMes(YearMonth mesAConsultar) {
        RankingMensual ranking = rankingRepository.findById(mesAConsultar.toString())
            .orElseThrow(() -> new RankingNoProcesadoException(mesAConsultar.toString()));

        List<PodioMensualDTO.PuestoGanador> destacadosDTO = new ArrayList<>();
        for (PuestoRanking puesto : ranking.GetPodio()) {
            destacadosDTO.add(new PodioMensualDTO.PuestoGanador(puesto.GetPosicion(), puesto.GetNombreUsuario(), puesto.GetMisionesCumplidasEnElMes()));
        }

        return new PodioMensualDTO(ranking.GetIdPeriodo(), destacadosDTO);
    }

    /**
     * Períodos que ya fueron procesados. El identificador usa YearMonth (yyyy-MM),
     * por lo que el orden descendente también es el cronológico.
     */
    @Transactional(readOnly = true)
    public List<String> ObtenerPeriodosDeRanking() {
        List<String> periodos = new ArrayList<>();
        rankingRepository.findAll().forEach(ranking -> periodos.add(ranking.GetIdPeriodo()));
        periodos.sort(Comparator.reverseOrder());
        return periodos;
    }
}
