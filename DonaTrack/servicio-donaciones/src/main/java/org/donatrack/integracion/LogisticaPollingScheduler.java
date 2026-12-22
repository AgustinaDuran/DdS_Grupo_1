package org.donatrack.integracion;

import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.EstadoDonacion;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.integracion.broker.BrokerLogistica;
import org.donatrack.integracion.dto.ContactoNotificacion;
import org.donatrack.integracion.dto.EntregaResponse;
import org.donatrack.integracion.dto.NotificacionRequest;
import org.donatrack.integracion.dto.RegistrarDonacionRequest;
import org.donatrack.integracion.IncentivosClient;
import org.donatrack.repository.DonacionesRepository;
import org.donatrack.service.NecesidadesService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Servicio de Donaciones — Notificaciones de Eventos por Logística (Entrega 3).
 *
 * Como Logística no puede invocar a Donaciones ni a Notificaciones, este componente hace
 * polling de las entregas de Logística y, al detectar un cambio respecto del estado local de
 * la donación, dispara la notificación correspondiente y sincroniza el estado local.
 */
@Component
public class LogisticaPollingScheduler {

    private static final Logger log = LoggerFactory.getLogger(LogisticaPollingScheduler.class);

    private final BrokerLogistica brokerLogistica;
    private final DonacionesRepository donacionesRepository;
    private final NotificacionesClient notificacionesClient;
    private final IncentivosClient incentivosClient;
    private final DestinatarioResolver destinatarioResolver;
    private final TransactionTemplate transactionTemplate;
    private final NecesidadesService necesidadesService;

    @Value("${donatrack.seguimiento.url:http://localhost:3000/seguimiento}")
    private String seguimientoUrl;

    @Value("${services.admin.contacto.medio:MAIL}")
    private String adminMedio;

    @Value("${services.admin.contacto.valor:admin@donatrack.org}")
    private String adminValor;

    public LogisticaPollingScheduler(BrokerLogistica brokerLogistica, DonacionesRepository donacionesRepository,
                                     NotificacionesClient notificacionesClient, IncentivosClient incentivosClient,
                                     DestinatarioResolver destinatarioResolver, TransactionTemplate transactionTemplate,
                                     NecesidadesService necesidadesService) {
        this.brokerLogistica = brokerLogistica;
        this.donacionesRepository = donacionesRepository;
        this.notificacionesClient = notificacionesClient;
        this.incentivosClient = incentivosClient;
        this.destinatarioResolver = destinatarioResolver;
        this.transactionTemplate = transactionTemplate;
        this.necesidadesService = necesidadesService;
    }

    @Scheduled(fixedDelayString = "${logistica.polling.intervalo-ms:60000}")
    public void sincronizarEventosDeLogistica() {
        List<EntregaResponse> entregas = ultimaEntregaPorDonacion(brokerLogistica.listarEntregas());

        for (EntregaResponse entrega : entregas) {
            try {
                // El polling corre fuera de un request, sin sesión de Hibernate: sin una transacción
                // por entrega, leer las relaciones lazy de la donación (los representantes de la
                // entidad, el historial de estados) falla con LazyInitializationException.
                transactionTemplate.executeWithoutResult(status -> procesarEntrega(entrega));
            } catch (Exception e) {
                log.warn("Error procesando la entrega {} de Logística: {}", entrega.getId(), e.getMessage(), e);
            }
        }
    }

    /**
     * Una donación puede tener más de una entrega en Logística: si una queda no recibida y la
     * donación se replanifica, se crea otra. Sólo interesa el último intento.
     *
     * Comparar todas las entregas contra el único estado local de la donación haría que, ante
     * dos entregas en estados distintos, cada ciclo detecte una diferencia y vuelva a notificar
     * indefinidamente.
     *
     * Visible en el paquete para poder testear la selección sin levantar el ciclo completo.
     */
    List<EntregaResponse> ultimaEntregaPorDonacion(List<EntregaResponse> entregas) {
        Map<String, EntregaResponse> ultimas = new LinkedHashMap<>();
        for (EntregaResponse entrega : entregas) {
            if (entrega.getDonacionId() == null) {
                continue;
            }
            EntregaResponse previa = ultimas.get(entrega.getDonacionId());
            if (previa == null || esPosterior(entrega, previa)) {
                ultimas.put(entrega.getDonacionId(), entrega);
            }
        }
        return new ArrayList<>(ultimas.values());
    }

    /**
     * La fecha de creación ordena los intentos. Si falta, se usa el id: numérico en el proveedor
     * mock, ObjectId de Mongo en Logística propia (su prefijo es un timestamp, así que el mayor
     * en orden lexicográfico es el más reciente).
     */
    private boolean esPosterior(EntregaResponse candidata, EntregaResponse actual) {
        if (candidata.getFechaCreacion() != null && actual.getFechaCreacion() != null
                && !candidata.getFechaCreacion().equals(actual.getFechaCreacion())) {
            return candidata.getFechaCreacion().isAfter(actual.getFechaCreacion());
        }
        if (candidata.getId() == null) {
            return false;
        }
        return actual.getId() == null || compararIds(candidata.getId(), actual.getId()) > 0;
    }

    private int compararIds(String a, String b) {
        try {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        } catch (NumberFormatException e) {
            return a.compareTo(b);
        }
    }

    void procesarEntrega(EntregaResponse entrega) {
        TipoEstado estadoLogistica = mapearEstado(entrega);
        if (estadoLogistica == null) {
            return; // PENDIENTE sin camión u otros estados sin evento relevante
        }

        Long donacionId = parsearId(entrega.getDonacionId());
        if (donacionId == null) {
            log.warn("Entrega {} de Logística: donacionId inválido '{}'", entrega.getId(), entrega.getDonacionId());
            return;
        }

        Donacion donacion = donacionesRepository.findById(donacionId).orElse(null);
        if (donacion == null) {
            log.warn("Entrega {} de Logística: la donación {} no existe en Donaciones", entrega.getId(), donacionId);
            return;
        }

        EstadoDonacion estadoActual = donacion.getEstadoDonacion();
        TipoEstado actual = estadoActual != null ? estadoActual.getEstado() : null;
        if (actual == estadoLogistica) {
            return; // ya sincronizado / ya notificado
        }

        // El polling solo ve el estado actual de la entrega: entre dos consultas Logística pudo
        // avanzar más de un paso (por ejemplo, iniciar la ruta y confirmar la recepción en menos
        // de un minuto). En vez de descartar el salto, se recorren los estados intermedios para
        // que la donación nunca quede trabada y la trazabilidad no tenga huecos.
        List<TipoEstado> pasos = pasosHasta(actual, estadoLogistica);
        if (pasos.isEmpty()) {
            log.warn("Donación {}: se ignora estado {} de Logística (estado local {}); la entrega es de un intento anterior",
                    donacionId, estadoLogistica, actual);
            return;
        }

        List<Runnable> notificaciones = new ArrayList<>();
        TipoEstado anterior = actual;
        for (TipoEstado paso : pasos) {
            avanzar(donacion, paso, entrega, notificaciones);
            // Trazabilidad y auditoría de estados. El dashboard de logs filtra por este formato.
            log.info("Donación {}: {} -> {} (detectado en logística, camión {})",
                    donacionId, anterior, paso, entrega.getPatenteCamion());
            anterior = paso;
        }
        donacionesRepository.save(donacion);
        notificaciones.forEach(Runnable::run);
    }

    /** Recorrido normal de una donación desde que se asigna hasta que se entrega. */
    private static final List<TipoEstado> RECORRIDO = List.of(
            TipoEstado.ASIGNACION_REALIZADA,
            TipoEstado.LISTA_PARA_ENTREGAR,
            TipoEstado.EN_TRASLADO,
            TipoEstado.ENTREGADA);

    /**
     * Estados que la donación tiene que atravesar para pasar de {@code actual} a {@code destino}.
     * Vacío si el destino no se alcanza avanzando: el estado local está fuera del recorrido
     * (en depósito, vencida, entrega fallida) o ya está más adelante que lo que informa Logística.
     */
    static List<TipoEstado> pasosHasta(TipoEstado actual, TipoEstado destino) {
        int desde = RECORRIDO.indexOf(actual);
        boolean fallida = destino == TipoEstado.ENTREGA_FALLIDA;
        int hasta = RECORRIDO.indexOf(fallida ? TipoEstado.EN_TRASLADO : destino);
        if (desde < 0 || hasta < 0 || hasta < desde || (hasta == desde && !fallida)) {
            return List.of();
        }
        List<TipoEstado> pasos = new ArrayList<>(RECORRIDO.subList(desde + 1, hasta + 1));
        if (fallida) {
            pasos.add(TipoEstado.ENTREGA_FALLIDA);
        }
        return pasos;
    }

    /**
     * Aplica un paso a la donación. Las notificaciones se acumulan para enviarlas después de
     * guardar, así no se avisa de un cambio que no llegó a persistirse.
     */
    private void avanzar(Donacion donacion, TipoEstado paso, EntregaResponse entrega, List<Runnable> notificaciones) {
        switch (paso) {
            case LISTA_PARA_ENTREGAR -> donacion.siguiente();
            case EN_TRASLADO -> {
                donacion.siguiente();
                notificaciones.add(() -> notificarInicioRuta(donacion, entrega));
            }
            case ENTREGADA -> {
                donacion.siguiente();
                // La foto la carga la entidad al confirmar la recepción en Logística.
                if (entrega.getFotoComprobanteUrl() != null) {
                    donacion.setFotoEntrega(entrega.getFotoComprobanteUrl());
                }
                necesidadesService.registrarEntregaConfirmada(
                        donacion.getEntidadAEntregar() != null ? donacion.getEntidadAEntregar().getId() : null,
                        donacion.getSubcategoria() != null ? donacion.getSubcategoria().getId() : null,
                        donacion.getCantidadTotal(),
                        donacion.getEstadoDonacion().getDate().toLocalDate());
                notificaciones.add(() -> notificarEntregaExitosa(donacion, entrega));
            }
            case ENTREGA_FALLIDA -> {
                donacion.falloEnEstado(entrega.getMotivoNoRecibida());
                notificaciones.add(() -> notificarEntregaFallida(donacion, entrega));
            }
            default -> throw new IllegalStateException("Paso no soportado en el recorrido de entrega: " + paso);
        }
    }

    private String urlSeguimiento(Donacion donacion) {
        return seguimientoUrl + "?codigo=" + donacion.getCodigoSeguimiento();
    }

    private void notificarInicioRuta(Donacion donacion, EntregaResponse entrega) {
        String mensaje = "La donación #" + donacion.getId() + " salió del depósito en el camión "
                + entrega.getPatenteCamion() + ". Código de seguimiento: " + donacion.getCodigoSeguimiento()
                + ". Seguila en " + urlSeguimiento(donacion);
        EntidadBeneficiaria entidad = donacion.getEntidadAEntregar();
        if (entidad != null) {
            notificacionesClient.enviar(destinatarioResolver.paraEntidad(entidad, mensaje));
        }
        notificacionesClient.enviar(destinatarioResolver.paraDonante(donacion.getDonante(), mensaje));
    }

    private void notificarEntregaExitosa(Donacion donacion, EntregaResponse entrega) {
        String comprobante = "Comprobante de entrega — fecha/hora: "
        + (entrega.getFechaHoraEntrega() != null ? entrega.getFechaHoraEntrega() : "registrada")
        + ", camión responsable: " + entrega.getPatenteCamion() + ".";
        String mensaje = "La donación #" + donacion.getId() + " fue entregada correctamente. " + comprobante;
        EntidadBeneficiaria entidad = donacion.getEntidadAEntregar();
        if (entidad != null) {
            notificacionesClient.enviar(destinatarioResolver.paraEntidad(entidad, mensaje));
        }
        notificacionesClient.enviar(destinatarioResolver.paraDonante(donacion.getDonante(), mensaje));
        registrarEntregaEnIncentivos(donacion);
    }

    private void registrarEntregaEnIncentivos(Donacion donacion) {
        EntidadBeneficiaria entidad = donacion.getEntidadAEntregar();
        if (entidad == null) {
            log.warn("Donación {} entregada sin entidad beneficiaria; no se registra en Incentivos", donacion.getId());
            return;
        }

        String organizacion = entidad.getOrganizacion() != null
                ? entidad.getOrganizacion().getRazonSocial()
                : null;
        if (organizacion == null || organizacion.isBlank()) {
            if (entidad.getId() == null) {
                log.warn("Donación {} entregada con una entidad sin organización ni id; no se registra en Incentivos",
                        donacion.getId());
                return;
            }
            organizacion = "Entidad beneficiaria #" + entidad.getId();
        }

        String subcategoria = donacion.getSubcategoria() != null ? donacion.getSubcategoria().getNombre() : null;
        List<String> bienes = donacion.getItemBienes().stream()
                .map(item -> item.getBien().getNombre())
                .toList();
        List<ContactoNotificacion> contactos = destinatarioResolver
                .paraDonante(donacion.getDonante(), "").getContactos();
        RegistrarDonacionRequest request = new RegistrarDonacionRequest(
                subcategoria,
                bienes,
                organizacion,
                donacion.getFechaIngreso() != null ? donacion.getFechaIngreso().toLocalDate() : null,
                contactos,
                donacion.getId(),
                donacion.getCantidadTotal());
        request.setNombreUsuario(destinatarioResolver.nombreUsuarioDe(donacion.getDonante()));
        incentivosClient.registrarDonacion(
                destinatarioResolver.identificadorDe(donacion.getDonante()), request);
    }

    private void notificarEntregaFallida(Donacion donacion, EntregaResponse entrega) {
        String motivo = entrega.getMotivoNoRecibida() != null ? entrega.getMotivoNoRecibida() : "motivo no especificado";
        String mensaje = "La entrega de la donación #" + donacion.getId() + " no pudo concretarse ("
                + motivo + "). El caso será revisado.";
        EntidadBeneficiaria entidad = donacion.getEntidadAEntregar();
        if (entidad != null) {
            notificacionesClient.enviar(destinatarioResolver.paraEntidad(entidad, mensaje));
        }
        notificacionesClient.enviar(destinatarioResolver.paraDonante(donacion.getDonante(), mensaje));
        notificacionesClient.enviar(notificacionAdministradores(mensaje));
    }

    private NotificacionRequest notificacionAdministradores(String mensaje) {
        return new NotificacionRequest(
                null,
                "Administración DonaTrack",
                mensaje,
                List.of(new ContactoNotificacion(adminMedio, adminValor)));
    }

    /**
     * Estado de la donación que corresponde a la entrega. Una entrega PENDIENTE con camión ya
     * está en una ruta planificada pero no iniciada: la donación pasa a "Lista para entregar".
     */
    static TipoEstado mapearEstado(EntregaResponse entrega) {
        String estadoLogistica = entrega.getEstado();
        if (estadoLogistica == null) {
            return null;
        }
        return switch (estadoLogistica.toUpperCase()) {
            case "PENDIENTE" -> entrega.getPatenteCamion() != null && !entrega.getPatenteCamion().isBlank()
                    ? TipoEstado.LISTA_PARA_ENTREGAR
                    : null;
            case "EN_TRASLADO" -> TipoEstado.EN_TRASLADO;
            case "ENTREGADA" -> TipoEstado.ENTREGADA;
            case "NO_RECIBIDA" -> TipoEstado.ENTREGA_FALLIDA;
            default -> null;
        };
    }

    private Long parsearId(String id) {
        try {
            return id != null ? Long.parseLong(id.trim()) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
