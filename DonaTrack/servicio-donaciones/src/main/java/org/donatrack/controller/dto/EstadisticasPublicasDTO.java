package org.donatrack.controller.dto;

/**
 * Totales de los últimos días para la landing pública. Solo números agregados: ningún dato de
 * donantes ni de entidades.
 */
public record EstadisticasPublicasDTO(
        int dias,
        long donacionesRealizadas,
        long entidadesBeneficiadas) {
}
