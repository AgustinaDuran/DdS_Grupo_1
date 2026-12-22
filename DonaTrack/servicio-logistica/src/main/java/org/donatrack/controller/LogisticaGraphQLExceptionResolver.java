package org.donatrack.controller;

import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Errores de las consultas GraphQL con el mismo criterio que LogisticaExceptionHandler (REST).
 * Sin esto, Spring GraphQL responde cualquier excepción como "INTERNAL_ERROR for <id>": una
 * entrega inexistente se veía como error interno en vez de "Entrega no encontrada".
 */
@Component
public class LogisticaGraphQLExceptionResolver extends DataFetcherExceptionResolverAdapter {

    private static final Logger log = LoggerFactory.getLogger(LogisticaGraphQLExceptionResolver.class);

    @Override
    protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
        if (ex instanceof ResponseStatusException error) {
            HttpStatus status = HttpStatus.valueOf(error.getStatusCode().value());
            String reason = error.getReason();
            return construir(env, tipoDe(status), reason == null || reason.isBlank() ? status.getReasonPhrase() : reason);
        }
        if (ex instanceof IllegalArgumentException || ex instanceof IllegalStateException) {
            return construir(env, ErrorType.BAD_REQUEST, ex.getMessage() == null ? "Solicitud inválida." : ex.getMessage());
        }
        log.error("Error no controlado en una consulta GraphQL de Logística", ex);
        return construir(env, ErrorType.INTERNAL_ERROR, "Ocurrió un error inesperado.");
    }

    private static ErrorType tipoDe(HttpStatus status) {
        return switch (status) {
            case NOT_FOUND -> ErrorType.NOT_FOUND;
            case UNAUTHORIZED -> ErrorType.UNAUTHORIZED;
            case FORBIDDEN -> ErrorType.FORBIDDEN;
            default -> status.is4xxClientError() ? ErrorType.BAD_REQUEST : ErrorType.INTERNAL_ERROR;
        };
    }

    private static GraphQLError construir(DataFetchingEnvironment env, ErrorType tipo, String mensaje) {
        return GraphqlErrorBuilder.newError(env).errorType(tipo).message(mensaje).build();
    }
}
