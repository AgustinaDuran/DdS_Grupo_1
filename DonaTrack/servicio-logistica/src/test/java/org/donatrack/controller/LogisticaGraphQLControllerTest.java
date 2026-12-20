package org.donatrack.controller;

import org.donatrack.model.Entrega;
import org.donatrack.model.EstadoEntrega;
import org.donatrack.service.LogisticaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.GraphQlTest;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@GraphQlTest(LogisticaGraphQLController.class)
@Import(LogisticaGraphQLExceptionResolver.class)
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

    // Antes salía "INTERNAL_ERROR for <id>" y el front lo mostraba tal cual.
    @Test
    void unaEntregaInexistenteEsNotFoundConMensajeYNoErrorInterno() {
        given(logisticaService.ConsultarEntrega("no-existe"))
                .willThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Entrega no encontrada: no-existe"));

        graphQlTester.document("query { entrega(id: \"no-existe\") { id } }")
                .execute()
                .errors()
                .expect(error -> error.getErrorType() == ErrorType.NOT_FOUND
                        && "Entrega no encontrada: no-existe".equals(error.getMessage()))
                .verify();
    }
}
