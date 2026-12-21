package org.donatrack.service.excepciones;

// La necesidad pedida no existe o ya se eliminó (HTTP 404).
public class NecesidadNoEncontradaException extends RuntimeException {

    public NecesidadNoEncontradaException(String mensaje) {
        super(mensaje);
    }
}
