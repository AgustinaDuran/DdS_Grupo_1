package org.donatrack.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Pattern;

@Document(collection = "camiones")
public class Camion {
    /**
     * Patentes de cualquier país: de 4 a 10 letras y números, con al menos una letra y un número
     * (ABC123, AB123CD, ABC1D23, ABCD123, 1234ABC, ...). Espacios, guiones y puntos se descartan.
     */
    private static final Pattern PATRON_PATENTE = Pattern.compile("^(?=.*[A-Z])(?=.*[0-9])[A-Z0-9]{4,10}$");

    public static String normalizarPatente(String patente) {
        String normalizada = patente == null ? "" : patente.toUpperCase(Locale.ROOT).replaceAll("[\\s.-]", "");
        if (!PATRON_PATENTE.matcher(normalizada).matches()) {
            throw new IllegalArgumentException("Patente inválida: " + patente
                    + ". Usá de 4 a 10 letras y números, con al menos una letra y un número.");
        }
        return normalizada;
    }

    @Id
    private String patente;

    private Float capacidadVolumen;
    private Float altura;
    private Float capacidadCarga;

    private Boolean activo = true;

    private Double latitud;
    private Double longitud;
    private LocalDateTime ultimaActualizacionUbicacion;

    private RutaReparto rutaActiva;          // subdocumento embebido

    public Camion() {}

    public Camion(String patente, Float capacidadVolumen, Float altura, Float capacidadCarga) {
        this.patente = patente;
        this.capacidadVolumen = capacidadVolumen;
        this.altura = altura;
        this.capacidadCarga = capacidadCarga;
        this.activo = true;
    }

    /** Posición del camión en el mapa de seguimiento. */
    public void ubicarEn(Double latitud, Double longitud, LocalDateTime momento) {
        this.latitud = latitud;
        this.longitud = longitud;
        this.ultimaActualizacionUbicacion = momento;
    }

    public String getPatente() { return patente; }
    public void setPatente(String patente) { this.patente = patente; }
    public Float getCapacidadVolumen() { return capacidadVolumen; }
    public void setCapacidadVolumen(Float capacidadVolumen) { this.capacidadVolumen = capacidadVolumen; }
    public Float getAltura() { return altura; }
    public void setAltura(Float altura) { this.altura = altura; }
    public Float getCapacidadCarga() { return capacidadCarga; }
    public void setCapacidadCarga(Float capacidadCarga) { this.capacidadCarga = capacidadCarga; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
    public Double getLatitud() { return latitud; }
    public void setLatitud(Double latitud) { this.latitud = latitud; }
    public Double getLongitud() { return longitud; }
    public void setLongitud(Double longitud) { this.longitud = longitud; }
    public LocalDateTime getUltimaActualizacionUbicacion() { return ultimaActualizacionUbicacion; }
    public void setUltimaActualizacionUbicacion(LocalDateTime ultimaActualizacionUbicacion) { this.ultimaActualizacionUbicacion = ultimaActualizacionUbicacion; }
    public RutaReparto getRutaActiva() { return rutaActiva; }
    public void setRutaActiva(RutaReparto rutaActiva) { this.rutaActiva = rutaActiva; }
}