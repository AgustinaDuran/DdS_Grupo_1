package org.donatrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.usuario.DatosUsuario;
import org.donatrack.dominio.usuario.organizacion.Organizacion;
import org.donatrack.controller.dto.Donantes.CrearDonanteDTO;
import org.donatrack.controller.dto.Donantes.ImportacionCsvResultadoDTO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionOperations;

class ImportacionDonantesServiceTest {

    @Test
    void importaCreaActualizaYReportaFilasInvalidas() {
        DonantesService donantesService = mock(DonantesService.class);
        UsuariosService usuariosService = mock(UsuariosService.class);
        Donante existente = mock(Donante.class);
        Organizacion datosExistente = new Organizacion("Nombre anterior", "30-anterior");
        when(existente.getDatosUsuario()).thenReturn(datosExistente);
        when(existente.getId()).thenReturn(7L);
        when(donantesService.obtenerDonantePorId(7L)).thenReturn(Optional.of(existente));

        Map<String, Donante> indice = new HashMap<>();
        indice.put("ana@mail.com", existente);
        when(donantesService.indexarPorEmail()).thenReturn(indice);

        Donante creado = mock(Donante.class);
        Organizacion datosCreado = new Organizacion("Organizacion nueva", "30-nueva");
        when(creado.getDatosUsuario()).thenReturn(datosCreado);
        when(donantesService.registrarDonanteImportado(any(CrearDonanteDTO.class))).thenReturn(creado);

        String csv = "TipoPersona,TipoDoc,Documento,Nombre/Razon Social,Email,Telefono\n"
                + "HUMANA,DNI,123,Ana Actualizada,ANA@MAIL.COM,111\n"
                + "JURIDICA,CUIT,30-123,Arcos Plateados,empresa@mail.com,222\n"
                + "OTRO,DNI,999,Registro Invalido,invalido@mail.com,333\n";

        ImportacionCsvResultadoDTO resultado = new ImportacionDonantesService(donantesService, usuariosService,
                TransactionOperations.withoutTransaction(), 2)
                .generarDonantesDesdeCSV(new MockMultipartFile("file", "donantes.csv",
                        "text/csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        assertThat(resultado.getTotalProcesados()).isEqualTo(3);
        assertThat(resultado.getActualizados()).isEqualTo(1);
        assertThat(resultado.getCreados()).isEqualTo(1);
        assertThat(resultado.getErrores()).hasSize(1);
        assertThat(resultado.getErrores().get(0).getLinea()).isEqualTo(4);
        assertThat(datosExistente.getContactos()).extracting(Contacto::getValor).containsExactly("111");
        assertThat(datosCreado.getContactos()).extracting(Contacto::getValor).containsExactly("222");
        verify(donantesService, times(1)).registrarDonanteImportado(any(CrearDonanteDTO.class));
        verify(usuariosService).guardarUsuario(datosExistente);
    }

    // Con 20.000 filas la importación tarda minutos: corre en segundo plano y se consulta por id.
    // Un correo repetido en el archivo se procesa en orden: la segunda fila actualiza al que creó la primera.
    @Test
    void laImportacionCorreEnSegundoPlanoYSeConsultaPorId() throws Exception {
        DonantesService donantesService = mock(DonantesService.class);
        UsuariosService usuariosService = mock(UsuariosService.class);
        when(donantesService.indexarPorEmail()).thenReturn(new HashMap<>());
        Donante creado = mock(Donante.class);
        Organizacion datosCreado = new Organizacion("Arcos Plateados", "30-123");
        when(creado.getDatosUsuario()).thenReturn(datosCreado);
        when(creado.getId()).thenReturn(9L);
        when(donantesService.registrarDonanteImportado(any(CrearDonanteDTO.class))).thenReturn(creado);
        when(donantesService.obtenerDonantePorId(9L)).thenReturn(Optional.of(creado));

        String csv = "TipoPersona,TipoDoc,Documento,Nombre/Razon Social,Email,Telefono\n"
                + "JURIDICA,CUIT,30-123,Arcos Plateados,empresa@mail.com,222\n"
                + "JURIDICA,CUIT,30-123,Arcos Plateados SA,EMPRESA@mail.com,333\n"
                + "OTRO,DNI,999,Registro Invalido,invalido@mail.com,444\n";
        ImportacionDonantesService servicio = new ImportacionDonantesService(donantesService, usuariosService,
                TransactionOperations.withoutTransaction(), 4);

        ImportacionCsvResultadoDTO inicial = servicio.iniciarImportacion(new MockMultipartFile("file",
                "donantes.csv", "text/csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        assertThat(inicial.getId()).isNotBlank();
        assertThat(inicial.getTotalFilas()).isEqualTo(3);
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        ImportacionCsvResultadoDTO estado = servicio.consultarImportacion(inicial.getId()).orElseThrow();
        while (estado.estaEnCurso() && System.nanoTime() < limite) {
            Thread.sleep(20);
        }
        assertThat(estado.getEstado()).isEqualTo(ImportacionCsvResultadoDTO.FINALIZADA);
        assertThat(estado.getCreados()).isEqualTo(1);
        assertThat(estado.getActualizados()).isEqualTo(1);
        assertThat(estado.getCantidadErrores()).isEqualTo(1);
        assertThat(datosCreado.getRazonSocial()).isEqualTo("Arcos Plateados SA");
        assertThat(datosCreado.getContactos()).extracting(Contacto::getValor).containsExactly("333");
        verify(donantesService, times(1)).registrarDonanteImportado(any(CrearDonanteDTO.class));
        assertThat(servicio.consultarImportacion("no-existe")).isEmpty();
    }
}
