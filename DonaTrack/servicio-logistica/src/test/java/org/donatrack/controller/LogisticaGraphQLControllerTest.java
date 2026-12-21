package org.donatrack.controller;

import org.donatrack.model.Camion;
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

import java.time.LocalDateTime;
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

    // Sin la fecha en el schema, el listado de camiones del front mostraba siempre "Sin datos".
    @Test
    void losCamionesExponenSuUbicacionYCuandoSeActualizo() {
        Camion camion = new Camion("AB123CD", 10f, 2.5f, 1500f);
        camion.ubicarEn(-34.6037, -58.3816, LocalDateTime.of(2026, 11, 5, 11, 55, 30));
        given(logisticaService.listarCamiones()).willReturn(List.of(camion));

        graphQlTester.document("query { camiones { latitud longitud ultimaActualizacionUbicacion } }")
                .execute()
                .path("camiones[0].latitud").entity(Double.class).isEqualTo(-34.6037)
                .path("camiones[0].longitud").entity(Double.class).isEqualTo(-58.3816)
                .path("camiones[0].ultimaActualizacionUbicacion").entity(String.class).isEqualTo("2026-11-05T11:55:30");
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
