package org.donatrack.controller.dto;

import org.donatrack.model.EstadoEntrega;

public class FiltroEntregaGraphQLInput {

    private EstadoEntrega estado;
    private String donacionId;
    private String patenteCamion;

    public EstadoEntrega getEstado() {
        return estado;
    }

    public void setEstado(EstadoEntrega estado) {
        this.estado = estado;
    }

    public String getDonacionId() {
        return donacionId;
    }

    public void setDonacionId(String donacionId) {
        this.donacionId = donacionId;
    }

    public String getPatenteCamion() {
        return patenteCamion;
    }

    public void setPatenteCamion(String patenteCamion) {
        this.patenteCamion = patenteCamion;
    }
}
