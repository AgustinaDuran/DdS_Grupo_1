package org.donatrack.service.excepciones;

// La categoría o subcategoría pedida no existe (HTTP 404).
public class CategoriaNoEncontradaException extends RuntimeException {

    public CategoriaNoEncontradaException(String mensaje) {
        super(mensaje);
    }
}
