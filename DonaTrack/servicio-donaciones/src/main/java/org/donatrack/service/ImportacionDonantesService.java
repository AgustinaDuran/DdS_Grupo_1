package org.donatrack.service;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.donatrack.controller.dto.Donantes.ContactoDTO;
import org.donatrack.controller.dto.Donantes.CrearDonanteDTO;
import org.donatrack.controller.dto.Donantes.DonanteImportadoDTO;
import org.donatrack.controller.dto.Donantes.ImportacionCsvResultadoDTO;
import org.donatrack.controller.dto.Donantes.TipoDonante;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.usuario.DatosUsuario;
import org.donatrack.dominio.usuario.RolUsuario;
import org.donatrack.dominio.usuario.organizacion.Organizacion;
import org.donatrack.dominio.usuario.persona.Persona;
import org.donatrack.dominio.usuario.persona.TipoDocumento;
import org.donatrack.service.excepciones.TransicionEstadoInvalidaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Importación masiva de personas donantes desde un archivo CSV (Entrega 1).
 *
 * <p>Cada línea representa una persona donante (HUMANA o JURIDICA) y se resuelve con un upsert por
 * email (si el email ya existe se actualiza, si no se crea la cuenta en Keycloak y se le mandan las
 * credenciales, salvo con {@code donaciones.importacion.enviar-mails=false}). Para que la resolución sea eficiente sobre archivos grandes se construye una única
 * vez un índice email -> donante y se lo mantiene actualizado a medida que se crean registros.</p>
 *
 * <p>Con 20.000 filas el proceso tarda varios minutos (cada cuenta nueva pasa por Keycloak), así que
 * corre en segundo plano: {@link #iniciarImportacion} devuelve enseguida un id y el front consulta el
 * avance con {@link #consultarImportacion}. Las filas se procesan con varios hilos; las que comparten
 * email van en orden, una detrás de otra, para que el upsert dé el mismo resultado que en serie.</p>
 */
@Service
public class ImportacionDonantesService {

    private static final Logger log = LoggerFactory.getLogger(ImportacionDonantesService.class);
    // Cada cuántas filas se loguea el avance (el archivo de prueba tiene 20.000 filas).
    private static final int FILAS_POR_AVANCE = 1000;
    // Importaciones terminadas que se guardan en memoria para que el front pueda mostrar el resultado.
    private static final int IMPORTACIONES_GUARDADAS = 10;
    private static final String MEDIO_EMAIL = "MAIL";
    private static final String MEDIO_TELEFONO = "SMS";
    private static final int COLUMNAS_ESPERADAS = 6;

    private final DonantesService donantesService;
    private final UsuariosService usuariosService;
    private final TransactionOperations transacciones;
    private final int hilos;
    private final Map<String, ImportacionCsvResultadoDTO> importaciones = new ConcurrentHashMap<>();
    // Una importación por vez: dos en paralelo competirían por Keycloak y por los mismos correos.
    private final ExecutorService coordinador = Executors.newSingleThreadExecutor(
            tarea -> nombrarHilo(new Thread(tarea), "importacion-csv"));

    @Autowired
    public ImportacionDonantesService(DonantesService donantesService, UsuariosService usuariosService,
                                      PlatformTransactionManager transactionManager,
                                      @Value("${donaciones.importacion.hilos:4}") int hilos) {
        this(donantesService, usuariosService, new TransactionTemplate(transactionManager), hilos);
    }

    ImportacionDonantesService(DonantesService donantesService, UsuariosService usuariosService,
                               TransactionOperations transacciones, int hilos) {
        this.donantesService = donantesService;
        this.usuariosService = usuariosService;
        this.transacciones = transacciones;
        this.hilos = Math.max(1, hilos);
    }

    /**
     * Arranca la importación en segundo plano y devuelve su estado inicial (con el id para consultarla).
     * El archivo se copia en memoria: el temporal del multipart se borra cuando termina la request.
     */
    public ImportacionCsvResultadoDTO iniciarImportacion(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            log.warn("Importación CSV rechazada: archivo vacío o no provisto");
            ImportacionCsvResultadoDTO vacio = new ImportacionCsvResultadoDTO();
            vacio.registrarError(0, "El archivo está vacío o no fue provisto.");
            return vacio;
        }
        if (importaciones.values().stream().anyMatch(ImportacionCsvResultadoDTO::estaEnCurso)) {
            throw new TransicionEstadoInvalidaException(
                    "Ya hay una importación en curso. Esperá a que termine para subir otro archivo.");
        }
        byte[] contenido;
        try {
            contenido = archivo.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el archivo: " + e.getMessage());
        }

        ImportacionCsvResultadoDTO resultado = new ImportacionCsvResultadoDTO(UUID.randomUUID().toString());
        resultado.iniciar(contarFilas(contenido));
        olvidarImportacionesViejas();
        importaciones.put(resultado.getId(), resultado);
        log.info("Importación CSV {} encolada: archivo={}, bytes={}, filas={}",
                resultado.getId(), archivo.getOriginalFilename(), contenido.length, resultado.getTotalFilas());

        coordinador.submit(() -> {
            try {
                procesar(new ByteArrayInputStream(contenido), resultado);
                resultado.finalizar();
            } catch (RuntimeException e) {
                log.error("Importación CSV {} interrumpida", resultado.getId(), e);
                resultado.fallar("La importación se interrumpió: " + e.getMessage());
            }
        });
        return resultado;
    }

    public Optional<ImportacionCsvResultadoDTO> consultarImportacion(String id) {
        return Optional.ofNullable(importaciones.get(id));
    }

    /** Versión sincrónica (la usan los tests): procesa todo el archivo y devuelve el resultado final. */
    public ImportacionCsvResultadoDTO generarDonantesDesdeCSV(MultipartFile archivo) {
        ImportacionCsvResultadoDTO resultado = new ImportacionCsvResultadoDTO();
        if (archivo == null || archivo.isEmpty()) {
            log.warn("Importación CSV rechazada: archivo vacío o no provisto");
            resultado.registrarError(0, "El archivo está vacío o no fue provisto.");
            return resultado;
        }
        try {
            procesar(archivo.getInputStream(), resultado);
        } catch (IOException e) {
            log.error("Importación CSV: error de lectura del archivo", e);
            resultado.registrarError(0, "No se pudo leer el archivo: " + e.getMessage());
        }
        return resultado;
    }

    private void procesar(InputStream contenido, ImportacionCsvResultadoDTO resultado) {
        long inicio = System.currentTimeMillis();
        // email -> id del donante. Con ids (y no entidades) cada fila relee su donante en su propia
        // transacción: en un hilo de fondo no hay sesión abierta para la carga diferida.
        Map<String, Long> indice = new ConcurrentHashMap<>();
        donantesService.indexarPorEmail().forEach((email, donante) -> indice.put(email, donante.getId()));

        ExecutorService trabajadores = Executors.newFixedThreadPool(hilos,
                tarea -> nombrarHilo(new Thread(tarea), "importacion-csv-fila"));
        AtomicInteger hechas = new AtomicInteger();
        try (BufferedReader lector = new BufferedReader(new InputStreamReader(contenido, StandardCharsets.UTF_8))) {
            String encabezado = lector.readLine();
            if (encabezado == null) {
                log.warn("Importación CSV rechazada: sin encabezado ni datos");
                resultado.registrarError(0, "El archivo no contiene encabezado ni datos.");
                return;
            }
            char separador = detectarSeparador(encabezado);

            // La última tarea de cada email: la siguiente fila con ese email se encadena detrás.
            Map<String, CompletableFuture<Void>> ultimaPorEmail = new HashMap<>();
            List<CompletableFuture<Void>> tareas = new ArrayList<>();
            String linea;
            int numeroLinea = 1; // el encabezado es la línea 1
            while ((linea = lector.readLine()) != null) {
                numeroLinea++;
                if (linea.isBlank()) {
                    continue;
                }
                DonanteImportadoDTO fila;
                try {
                    fila = parsear(linea, separador);
                } catch (RuntimeException e) {
                    registrarError(resultado, numeroLinea, e);
                    continue;
                }
                String email = fila.getEmail().trim().toLowerCase();
                int lineaDeLaFila = numeroLinea;
                CompletableFuture<Void> anterior =
                        ultimaPorEmail.getOrDefault(email, CompletableFuture.completedFuture(null));
                CompletableFuture<Void> tarea = anterior.thenRunAsync(() -> {
                    procesarFila(fila, email, lineaDeLaFila, indice, resultado);
                    int total = hechas.incrementAndGet();
                    if (total % FILAS_POR_AVANCE == 0) {
                        log.info("Importación CSV: {} filas procesadas", total);
                    }
                }, trabajadores);
                ultimaPorEmail.put(email, tarea);
                tareas.add(tarea);
            }
            CompletableFuture.allOf(tareas.toArray(CompletableFuture[]::new)).join();
        } catch (IOException e) {
            log.error("Importación CSV: error de lectura del archivo", e);
            resultado.registrarError(0, "No se pudo leer el archivo: " + e.getMessage());
        } finally {
            trabajadores.shutdown();
        }

        log.info("Importación CSV finalizada: creados={}, actualizados={}, errores={}, duracionMs={}",
                resultado.getCreados(), resultado.getActualizados(), resultado.getCantidadErrores(),
                System.currentTimeMillis() - inicio);
    }

    /** Nunca lanza: un error en una fila se registra y no frena a las demás. */
    private void procesarFila(DonanteImportadoDTO fila, String email, int numeroLinea,
                              Map<String, Long> indice, ImportacionCsvResultadoDTO resultado) {
        try {
            Long existente = indice.get(email);
            if (existente != null) {
                transacciones.executeWithoutResult(estado -> actualizarDonante(existente, fila));
                resultado.registrarActualizado();
            } else {
                Donante creado = transacciones.execute(estado -> generarDonante(fila));
                if (creado != null && creado.getId() != null) {
                    indice.put(email, creado.getId());
                }
                resultado.registrarCreado();
            }
        } catch (RuntimeException e) {
            registrarError(resultado, numeroLinea, e);
        }
    }

    private static void registrarError(ImportacionCsvResultadoDTO resultado, int numeroLinea, Exception e) {
        // Sólo número de línea y motivo: la fila tiene datos personales (email, documento, teléfono).
        log.warn("Importación CSV: línea {} con error: {}", numeroLinea, e.getMessage());
        resultado.registrarError(numeroLinea, e.getMessage());
    }

    private Donante generarDonante(DonanteImportadoDTO fila) {
        Donante creado = donantesService.registrarDonanteImportado(mapearACrearDonanteDTO(fila));
        // Dentro de la misma transacción del alta: el teléfono se guarda junto con el donante.
        agregarTelefono(creado.getDatosUsuario(), fila.getTelefono());
        return creado;
    }

    private static int contarFilas(byte[] contenido) {
        int lineas = 0;
        boolean hayTexto = false;
        for (byte b : contenido) {
            if (b == '\n') {
                if (hayTexto) lineas++;
                hayTexto = false;
            } else if (b != '\r' && b != ' ' && b != '\t') {
                hayTexto = true;
            }
        }
        if (hayTexto) lineas++;
        return Math.max(lineas - 1, 0); // sin el encabezado
    }

    private void olvidarImportacionesViejas() {
        if (importaciones.size() < IMPORTACIONES_GUARDADAS) return;
        importaciones.values().stream()
                .filter(importacion -> !importacion.estaEnCurso())
                .min((a, b) -> a.getInicio().compareTo(b.getInicio()))
                .ifPresent(masVieja -> importaciones.remove(masVieja.getId()));
    }

    private static Thread nombrarHilo(Thread hilo, String nombre) {
        hilo.setName(nombre + "-" + hilo.getId());
        hilo.setDaemon(true);
        return hilo;
    }

    private DonanteImportadoDTO parsear(String linea, char separador) {
        String[] campos = linea.split(java.util.regex.Pattern.quote(String.valueOf(separador)), -1);
        if (campos.length < COLUMNAS_ESPERADAS) {
            throw new IllegalArgumentException("Se esperaban " + COLUMNAS_ESPERADAS
                    + " columnas y se encontraron " + campos.length + ".");
        }

        String tipoPersonaRaw = campos[0].trim();
        String email = campos[4].trim();

        if (email.isEmpty()) {
            throw new IllegalArgumentException("El email es obligatorio.");
        }

        TipoDonante tipoPersona;
        try {
            tipoPersona = TipoDonante.valueOf(tipoPersonaRaw.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("TipoPersona inválido: '" + tipoPersonaRaw
                    + "'. Valores admitidos: HUMANA, JURIDICA.");
        }

        String nombreRazonSocial = campos[3].trim();
        if (nombreRazonSocial.isEmpty()) {
            throw new IllegalArgumentException("El nombre / razón social es obligatorio.");
        }

        return new DonanteImportadoDTO(
                tipoPersona,
                campos[1].trim(),
                campos[2].trim(),
                nombreRazonSocial,
                email,
                campos[5].trim());
    }

    private CrearDonanteDTO mapearACrearDonanteDTO(DonanteImportadoDTO fila) {
        CrearDonanteDTO dto = new CrearDonanteDTO();
        dto.setTipo(fila.getTipoPersona());
        dto.setContactoDTOPredeterminado(new ContactoDTO(MEDIO_EMAIL, fila.getEmail()));

        if (fila.getTipoPersona() == TipoDonante.HUMANA) {
            dto.setTipoUsuario(RolUsuario.PERSONA);
            String[] nombreApellido = separarNombreApellido(fila.getNombreRazonSocial());
            dto.setNombre(nombreApellido[0]);
            dto.setApellido(nombreApellido[1]);
            dto.setTipoDocumento(TipoDocumento.desde(fila.getTipoDoc()));
            dto.setNumeroDocumento(fila.getDocumento());
        } else {
            dto.setTipoUsuario(RolUsuario.ORGANIZACION);
            dto.setRazonSocial(fila.getNombreRazonSocial());
            dto.setCuit(fila.getDocumento());
        }
        return dto;
    }

    /**
     * Actualiza y persiste los datos del donante existente. El email, clave del upsert, no se modifica.
     * Relee el donante dentro de la transacción de la fila.
     */
    private void actualizarDonante(Long donanteId, DonanteImportadoDTO fila) {
        Donante existente = donantesService.obtenerDonantePorId(donanteId)
                .orElseThrow(() -> new IllegalStateException("El donante del correo ya no existe."));
        DatosUsuario datos = existente.getDatosUsuario();
        if (datos instanceof Persona persona) {
            String[] nombreApellido = separarNombreApellido(fila.getNombreRazonSocial());
            persona.setNombre(nombreApellido[0]);
            persona.setApellido(nombreApellido[1]);
            TipoDocumento tipoDocumento = TipoDocumento.desde(fila.getTipoDoc());
            persona.setDocumento(tipoDocumento, tipoDocumento.normalizar(fila.getDocumento()));
        } else if (datos instanceof Organizacion organizacion) {
            organizacion.setRazonSocial(fila.getNombreRazonSocial());
            organizacion.setCuit(fila.getDocumento());
        }
        agregarTelefono(datos, fila.getTelefono());
        usuariosService.guardarUsuario(datos);
    }

    /** Reemplaza (o agrega) el contacto telefónico del usuario si la fila trae teléfono. */
    private void agregarTelefono(DatosUsuario datos, String telefono) {
        if (datos == null || telefono == null || telefono.isBlank()) {
            return;
        }
        datos.getContactos().removeIf(c -> MEDIO_TELEFONO.equalsIgnoreCase(c.getMedio()));
        datos.agregarContacto(new Contacto(MEDIO_TELEFONO, telefono.trim()));
    }

    private String[] separarNombreApellido(String nombreCompleto) {
        String limpio = nombreCompleto.trim();
        int corte = limpio.indexOf(' ');
        if (corte < 0) {
            return new String[]{limpio, ""};
        }
        return new String[]{limpio.substring(0, corte), limpio.substring(corte + 1).trim()};
    }

    private char detectarSeparador(String encabezado) {
        long puntoYComa = encabezado.chars().filter(c -> c == ';').count();
        long comas = encabezado.chars().filter(c -> c == ',').count();
        return puntoYComa > comas ? ';' : ',';
    }
}
