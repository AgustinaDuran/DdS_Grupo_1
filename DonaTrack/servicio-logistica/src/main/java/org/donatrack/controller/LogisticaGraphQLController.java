package org.donatrack.controller;

import org.donatrack.controller.dto.FiltroEntregaGraphQLInput;
import org.donatrack.model.Camion;
import org.donatrack.model.Entrega;
import org.donatrack.model.RutaReparto;
import org.donatrack.service.LogisticaService;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

import java.util.List;

@Controller
public class LogisticaGraphQLController {

    private final LogisticaService logisticaService;

    public LogisticaGraphQLController(LogisticaService logisticaService) {
        this.logisticaService = logisticaService;
    }

    @QueryMapping
    public List<Entrega> entregas(@Argument FiltroEntregaGraphQLInput filtro) {
        if (filtro == null) {
            return logisticaService.buscarEntregas(null, null, null);
        }
        return logisticaService.buscarEntregas(
                filtro.getEstado(),
                filtro.getDonacionId(),
                filtro.getPatenteCamion());
    }

    @QueryMapping
    public Entrega entrega(@Argument String id) {
        return logisticaService.ConsultarEntrega(id);
    }

    @QueryMapping
    public List<Camion> camiones() {
        return logisticaService.listarCamiones();
    }

    @QueryMapping
    public List<RutaReparto> rutasActivas() {
        return logisticaService.listarRutasActivas();
    }
}
