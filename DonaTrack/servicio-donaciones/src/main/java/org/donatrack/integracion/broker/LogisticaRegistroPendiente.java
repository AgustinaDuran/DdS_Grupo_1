package org.donatrack.integracion.broker;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "logistica_registros_pendientes")
public class LogisticaRegistroPendiente {

    private static final long MAX_BACKOFF_MINUTES = 60;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Lob
    @Column(name = "solicitud_json", nullable = false)
    private String solicitudJson;

    @Column(name = "intentos", nullable = false)
    private int intentos;

    @Column(name = "proximo_intento", nullable = false)
    private LocalDateTime proximoIntento;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    protected LogisticaRegistroPendiente() {
    }

    public LogisticaRegistroPendiente(String solicitudJson, LocalDateTime ahora) {
        this.solicitudJson = solicitudJson;
        this.creadoEn = ahora;
        this.proximoIntento = ahora.plusMinutes(1);
    }

    public Long getId() {
        return id;
    }

    public String getSolicitudJson() {
        return solicitudJson;
    }

    public int getIntentos() {
        return intentos;
    }

    public LocalDateTime getProximoIntento() {
        return proximoIntento;
    }

    public void programarReintento(LocalDateTime ahora) {
        intentos++;
        long minutos = Math.min(1L << Math.min(intentos - 1, 6), MAX_BACKOFF_MINUTES);
        proximoIntento = ahora.plusMinutes(minutos);
    }
}
