package org.donatrack.service.excepciones;

// Se intentó dar de baja una necesidad que ya se satisfizo (HTTP 409): queda como registro de lo recibido.
public class NecesidadSatisfechaException extends RuntimeException {

    public NecesidadSatisfechaException(String mensaje) {
        super(mensaje);
    }
}
