package org.donatrack.controller.dto.Donantes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Estado y resultado de una importación masiva de personas donantes por CSV.
 *
 * <p>La importación corre en segundo plano: el front la consulta por {@code id} mientras
 * {@code estado} sea {@code EN_CURSO}. Reporta cuántos registros se crearon, cuántos se actualizaron
 * (upsert por email) y el detalle de las filas que no se pudieron procesar.</p>
 *
 * <p>Varios hilos la actualizan a la vez, por eso todos los métodos están sincronizados.</p>
 */
public class ImportacionCsvResultadoDTO {

    public static final String EN_CURSO = "EN_CURSO";
    public static final String FINALIZADA = "FINALIZADA";
    public static final String FALLIDA = "FALLIDA";

    /** Con 20.000 filas mal armadas la respuesta sería enorme: se guardan las primeras y se cuenta el resto. */
    static final int MAX_ERRORES_GUARDADOS = 500;

    private final String id;
    private String estado = FINALIZADA;
    private String mensaje;
    private int totalFilas;
    private int totalProcesados;
    private int creados;
    private int actualizados;
    private int cantidadErrores;
    private final List<ErrorImportacion> errores = new ArrayList<>();
    private final LocalDateTime inicio = LocalDateTime.now();
    private LocalDateTime fin;

    public ImportacionCsvResultadoDTO() {
        this(null);
    }

    public ImportacionCsvResultadoDTO(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public synchronized String getEstado() {
        return estado;
    }

    public synchronized String getMensaje() {
        return mensaje;
    }

    public synchronized int getTotalFilas() {
        return totalFilas;
    }

    public synchronized int getTotalProcesados() {
        return totalProcesados;
    }

    public synchronized int getCreados() {
        return creados;
    }

    public synchronized int getActualizados() {
        return actualizados;
    }

    public synchronized int getCantidadErrores() {
        return cantidadErrores;
    }

    /** Copia ordenada por línea: los hilos terminan las filas en cualquier orden. */
    public synchronized List<ErrorImportacion> getErrores() {
        List<ErrorImportacion> copia = new ArrayList<>(errores);
        copia.sort(Comparator.comparingInt(ErrorImportacion::getLinea));
        return copia;
    }

    public LocalDateTime getInicio() {
        return inicio;
    }

    public synchronized LocalDateTime getFin() {
        return fin;
    }

    public synchronized boolean estaEnCurso() {
        return EN_CURSO.equals(estado);
    }

    public synchronized void iniciar(int totalFilas) {
        this.estado = EN_CURSO;
        this.totalFilas = totalFilas;
    }

    public synchronized void finalizar() {
        this.estado = FINALIZADA;
        this.fin = LocalDateTime.now();
    }

    public synchronized void fallar(String mensaje) {
        this.estado = FALLIDA;
        this.mensaje = mensaje;
        this.fin = LocalDateTime.now();
    }

    public synchronized void registrarCreado() {
        this.creados++;
        this.totalProcesados++;
    }

    public synchronized void registrarActualizado() {
        this.actualizados++;
        this.totalProcesados++;
    }

    public synchronized void registrarError(int linea, String motivo) {
        if (errores.size() < MAX_ERRORES_GUARDADOS) {
            this.errores.add(new ErrorImportacion(linea, motivo));
        }
        this.cantidadErrores++;
        this.totalProcesados++;
    }

    public static class ErrorImportacion {
        private final int linea;
        private final String motivo;

        public ErrorImportacion(int linea, String motivo) {
            this.linea = linea;
            this.motivo = motivo;
        }

        public int getLinea() {
            return linea;
        }

        public String getMotivo() {
            return motivo;
        }
    }
}
