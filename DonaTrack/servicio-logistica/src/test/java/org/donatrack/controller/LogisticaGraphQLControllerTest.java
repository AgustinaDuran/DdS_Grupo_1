package org.donatrack.controller;

import org.donatrack.model.Entrega;
import org.donatrack.model.EstadoEntrega;
import org.donatrack.service.LogisticaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.GraphQlTest;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@GraphQlTest(LogisticaGraphQLController.class)
class LogisticaGraphQLControllerTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private LogisticaService logisticaService;

    @Test
    void filtrarEntregasYSeleccionarSoloCamposSolicitados() {
        Entrega entrega = new Entrega("donacion-42", "Calle 123");
        entrega.setId("entrega-7");
        given(logisticaService.buscarEntregas(EstadoEntrega.PENDIENTE, "donacion-42", null))
                .willReturn(List.of(entrega));

        graphQlTester.document("""
                query {
                    entregas(filtro: { estado: PENDIENTE, donacionId: "donacion-42" }) {
                        id
                        estado
                    }
                }
                """)
                .execute()
                .path("entregas[0].id").entity(String.class).isEqualTo("entrega-7")
                .path("entregas[0].estado").entity(String.class).isEqualTo("PENDIENTE");

        then(logisticaService).should()
                .buscarEntregas(EstadoEntrega.PENDIENTE, "donacion-42", null);
    }
}
