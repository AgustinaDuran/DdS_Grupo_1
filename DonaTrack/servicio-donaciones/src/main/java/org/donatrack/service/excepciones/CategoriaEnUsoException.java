package org.donatrack.service.excepciones;

// No se puede borrar una categoría o subcategoría que todavía se usa (HTTP 409).
public class CategoriaEnUsoException extends RuntimeException {

    public CategoriaEnUsoException(String mensaje) {
        super(mensaje);
    }
}
