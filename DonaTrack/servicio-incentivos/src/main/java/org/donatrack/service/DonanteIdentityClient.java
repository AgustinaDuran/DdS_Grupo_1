package org.donatrack.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class DonanteIdentityClient {

    private static final Logger log = LoggerFactory.getLogger(DonanteIdentityClient.class);

    private final RestClient restClient;

    public DonanteIdentityClient(@Value("${services.donaciones.url:http://localhost:8080}") String baseUrl) {
        this.restClient = RestClient.create(baseUrl);
    }

    public Long buscarIdPorIdentidad(String subject, String token) {
        try {
            DonanteIdentityResponse response = restClient.get()
                    .uri("/api/donantes/por-identidad/{subject}", subject)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(DonanteIdentityResponse.class);
            return response != null ? response.id() : null;
        } catch (HttpClientErrorException exception) {
            return null;
        } catch (RestClientException exception) {
            log.error("No se pudo validar la identidad del donante contra Donaciones", exception);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo validar la identidad del donante.");
        }
    }

    private record DonanteIdentityResponse(Long id) {
    }
}
