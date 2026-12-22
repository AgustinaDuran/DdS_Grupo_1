package org.donatrack.service;

import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;
import org.donatrack.controller.dto.CrearNotificacionDTO;
import org.donatrack.model.Contacto;
import org.donatrack.model.MedioEnvio;
import org.donatrack.model.Notificacion;
import org.donatrack.repository.NotificacionesRepository;
import org.donatrack.util.Enmascarar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class Notificador {

    private static final Logger log = LoggerFactory.getLogger(Notificador.class);
    static final int TAMANIO_MAXIMO = 50;

    private final NotificacionesRepository notificacionesRepository;
    private final MedioEnvioFactory medioEnvioFactory;
    private final MeterRegistry meterRegistry;

    public Notificador(NotificacionesRepository notificacionesRepository,
            MedioEnvioFactory medioEnvioFactory, MeterRegistry meterRegistry) {
        this.notificacionesRepository = notificacionesRepository;
        this.medioEnvioFactory = medioEnvioFactory;
        this.meterRegistry = meterRegistry;
    }

    public Notificacion notificar(CrearNotificacionDTO crearNotificacionDTO) {

        List<Contacto> contactos = crearNotificacionDTO.getContactos();
        String nombreDestinatario = crearNotificacionDTO.getNombreDestinatario();

        Contacto contactoSeleccionado = contactos.stream()
                .filter(c -> medioEnvioFactory.soporta(c.getTipo()))
                .findFirst()
                .orElse(null);

        if (contactoSeleccionado == null) {
            return registrarSinMedioDisponible(crearNotificacionDTO, contactos);
        }

        MedioEnvio medio = medioEnvioFactory.crear(
                contactoSeleccionado.getTipo(), contactoSeleccionado.getValor());

        Notificacion notificacion = new Notificacion(
                contactoSeleccionado.getValor(),
                nombreDestinatario,
                crearNotificacionDTO.getMensaje(),
                medio);

        Exception fallo = null;
        try {
            medio.notificar(nombreDestinatario, notificacion.getMensaje());
            notificacion.marcarComoEnviada();
            contar(contactoSeleccionado.getTipo(), "enviada");
        } catch (Exception e) {
            fallo = e;
            notificacion.marcarComoFallida(e.getMessage());
            contar(contactoSeleccionado.getTipo(), "fallida");
        }

        // Se loguea después del save para que la notificación ya tenga id. El destino va enmascarado.
        this.notificacionesRepository.save(notificacion);
        String destino = Enmascarar.contacto(notificacion.getDestinatario());
        if (fallo == null) {
            log.info("Notificacion {} enviada a '{}' por {}: estado=ENVIADA",
                    notificacion.getId(), destino, contactoSeleccionado.getTipo());
        } else {
            log.error("Notificacion {} fallida hacia '{}' por {}: {}",
                    notificacion.getId(), destino, contactoSeleccionado.getTipo(), fallo.getMessage(), fallo);
        }
        return notificacion;
    }

    /**
     * Ningun contacto usa un medio implementado: se deja registro del intento
     * en lugar de descartarlo en silencio.
     */
    private Notificacion registrarSinMedioDisponible(CrearNotificacionDTO dto, List<Contacto> contactos) {
        String tipos = contactos.stream()
                .map(Contacto::getTipo)
                .reduce((a, b) -> a + ", " + b)
                .orElse("ninguno");

        String destino = contactos.isEmpty() ? "desconocido" : contactos.get(0).getValor();
        String motivo = "Ningun contacto usa un medio de envio implementado (recibidos: " + tipos + ").";

        Notificacion notificacion = new Notificacion(
                destino, dto.getNombreDestinatario(), dto.getMensaje(), null);
        notificacion.marcarComoFallida(motivo);
        // medio "ninguno": el tipo recibido puede ser cualquier texto y no se usa como tag (cardinalidad).
        contar(null, "sin_medio");

        this.notificacionesRepository.save(notificacion);
        log.warn("Notificacion {} no enviada a '{}': {}", notificacion.getId(), Enmascarar.contacto(destino), motivo);

        return notificacion;
    }

    /** Métrica donatrack.notificaciones{medio, resultado}. Acá sólo llegan medios soportados o null. */
    private void contar(String tipoContacto, String resultado) {
        String medio = tipoContacto == null ? "ninguno" : tipoContacto.trim().toLowerCase();
        if (medio.equals("email")) {
            medio = "mail"; // MAIL y EMAIL son el mismo medio: una sola serie
        }
        meterRegistry.counter("donatrack.notificaciones", "medio", medio, "resultado", resultado).increment();
    }

    /** Historial paginado, las más recientes primero. El tamaño se acota a 1..TAMANIO_MAXIMO. */
    public Page<Notificacion> obtenerNotificaciones(int pagina, int tamanio) {
        PageRequest pedido = PageRequest.of(
                Math.max(pagina, 0),
                Math.clamp(tamanio, 1, TAMANIO_MAXIMO),
                Sort.by(Sort.Direction.DESC, "fechaEnvio").and(Sort.by(Sort.Direction.DESC, "id")));
        return this.notificacionesRepository.findAll(pedido);
    }
}
