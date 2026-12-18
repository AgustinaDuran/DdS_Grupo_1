package org.donatrack.controller.dto;

public class EntregaEntranteDTO {
    private String donacionId;
    private String direccionDestino;
    private String idempotencyKey;

    public EntregaEntranteDTO() {}

    public String getDonacionId() { return donacionId; }
    public void setDonacionId(String donacionId) { this.donacionId = donacionId; }
    public String getDireccionDestino() { return direccionDestino; }
    public void setDireccionDestino(String direccionDestino) { this.direccionDestino = direccionDestino; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}