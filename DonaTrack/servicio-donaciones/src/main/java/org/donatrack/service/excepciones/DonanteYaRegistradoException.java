package org.donatrack.service.excepciones;

// La cuenta que inició sesión ya tiene un donante, o el email ya es de otro donante (HTTP 409).
public class DonanteYaRegistradoException extends RuntimeException {

    public DonanteYaRegistradoException(String mensaje) {
        super(mensaje);
    }
}
