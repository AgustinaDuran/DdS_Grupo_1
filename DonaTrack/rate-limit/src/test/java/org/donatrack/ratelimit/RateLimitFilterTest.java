package org.donatrack.ratelimit;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.security.Principal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private RateLimitProperties propiedades;
    private SimpleMeterRegistry metricas;
    private RateLimitFilter filtro;

    @BeforeEach
    void setUp() {
        propiedades = new RateLimitProperties();
        propiedades.setLimite(3);
        propiedades.setVentana(Duration.ofMinutes(1));
        metricas = new SimpleMeterRegistry();
        filtro = new RateLimitFilter(propiedades, metricas);
    }

    @Test
    void dejaPasarHastaElLimiteYDespuesResponde429() throws Exception {
        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse respuesta = ejecutar(anonimo("10.0.0.1"));
            assertThat(respuesta.getStatus()).isEqualTo(200);
            assertThat(respuesta.getHeader("RateLimit")).contains("limit=3", "remaining=" + (2 - i));
            assertThat(respuesta.getHeader("RateLimit-Policy")).isEqualTo("3;w=60");
        }

        MockHttpServletResponse rechazada = ejecutar(anonimo("10.0.0.1"));

        assertThat(rechazada.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(rechazada.getHeader("Retry-After"))).isBetween(1L, 60L);
        assertThat(rechazada.getContentType()).startsWith("application/json");
        assertThat(rechazada.getContentAsString())
                .contains("\"status\":429", "\"codigo\":\"DEMASIADAS_SOLICITUDES\"", "Demasiadas solicitudes");
        assertThat(metricas.get(RateLimitFilter.METRICA_RECHAZOS).tag("tipo", "ip").counter().count())
                .isEqualTo(1.0);
    }

    @Test
    void laSolicitudRechazadaNoLlegaAlController() throws Exception {
        for (int i = 0; i < 3; i++) {
            ejecutar(anonimo("10.0.0.1"));
        }
        MockFilterChain cadena = new MockFilterChain();

        filtro.doFilter(anonimo("10.0.0.1"), new MockHttpServletResponse(), cadena);

        assertThat(cadena.getRequest()).isNull();
    }

    @Test
    void losHealthchecksNuncaSeLimitan() throws Exception {
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest request = anonimo("10.0.0.1");
            request.setRequestURI("/actuator/health");
            assertThat(ejecutar(request).getStatus()).isEqualTo(200);
        }
    }

    @Test
    void lasRutasInternasNoSeLimitanYLasDemasSi() throws Exception {
        propiedades.setRutasInternas(java.util.List.of("/api/incentivos/donantes/*/donaciones"));
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest request = anonimo("172.18.0.5");
            request.setMethod("POST");
            request.setRequestURI("/api/incentivos/donantes/juan/donaciones");
            assertThat(ejecutar(request).getStatus()).isEqualTo(200);
        }

        for (int i = 0; i < 3; i++) {
            ejecutar(anonimo("172.18.0.5"));
        }
        assertThat(ejecutar(anonimo("172.18.0.5")).getStatus()).isEqualTo(429);
    }

    @Test
    void cadaUsuarioAutenticadoTieneSuPropioCupoAunqueVenganDeLaMismaIp() throws Exception {
        for (int i = 0; i < 3; i++) {
            ejecutar(autenticado("usuario-a"));
        }

        assertThat(ejecutar(autenticado("usuario-a")).getStatus()).isEqualTo(429);
        assertThat(ejecutar(autenticado("usuario-b")).getStatus()).isEqualTo(200);
        assertThat(metricas.get(RateLimitFilter.METRICA_RECHAZOS).tag("tipo", "usuario").counter().count())
                .isEqualTo(1.0);
    }

    @Test
    void elAnonimoSeIdentificaPorElPrimerValorDeXForwardedFor() throws Exception {
        for (int i = 0; i < 3; i++) {
            ejecutar(conXForwardedFor("200.1.1.1, 10.0.0.5"));
        }

        assertThat(ejecutar(conXForwardedFor("200.1.1.1")).getStatus()).isEqualTo(429);
        assertThat(ejecutar(conXForwardedFor("200.2.2.2, 10.0.0.5")).getStatus()).isEqualTo(200);
    }

    @Test
    void sinConfiarEnXForwardedForUsaLaIpDeLaConexion() throws Exception {
        propiedades.setConfiarXForwardedFor(false);
        for (int i = 0; i < 3; i++) {
            ejecutar(conXForwardedFor("200.1.1." + i));
        }

        assertThat(ejecutar(conXForwardedFor("200.9.9.9")).getStatus()).isEqualTo(429);
    }

    @Test
    void deshabilitadoNoLimitaNada() throws Exception {
        propiedades.setEnabled(false);
        for (int i = 0; i < 10; i++) {
            assertThat(ejecutar(anonimo("10.0.0.1")).getStatus()).isEqualTo(200);
        }
    }

    private MockHttpServletResponse ejecutar(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filtro.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private static MockHttpServletRequest anonimo(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/categorias");
        request.setRemoteAddr(ip);
        return request;
    }

    private static MockHttpServletRequest autenticado(String sub) {
        MockHttpServletRequest request = anonimo("172.18.0.1");
        Principal principal = () -> sub;
        request.setUserPrincipal(principal);
        return request;
    }

    private static MockHttpServletRequest conXForwardedFor(String valor) {
        MockHttpServletRequest request = anonimo("172.18.0.1");
        request.addHeader("X-Forwarded-For", valor);
        return request;
    }
}
