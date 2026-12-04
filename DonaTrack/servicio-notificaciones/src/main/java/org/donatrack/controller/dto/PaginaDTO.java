package org.donatrack.controller.dto;

import java.util.List;

import org.springframework.data.domain.Page;

// Página genérica para las respuestas paginadas, con la misma forma que la de Donaciones.
// Se usa en lugar de serializar PageImpl, porque Spring advierte que su JSON no es estable entre versiones.
public record PaginaDTO<T>(
        List<T> contenido,
        int pagina,
        int tamanio,
        long totalElementos,
        int totalPaginas) {

    public static <T> PaginaDTO<T> de(Page<T> pagina) {
        return new PaginaDTO<>(
                pagina.getContent(),
                pagina.getNumber(),
                pagina.getSize(),
                pagina.getTotalElements(),
                pagina.getTotalPages());
    }
}
