package org.donatrack.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.donatrack.controller.dto.Donantes.CrearDonanteDTO;
import org.donatrack.controller.dto.Donantes.ActualizarDonanteDTO;
import org.donatrack.controller.dto.Donantes.ImportacionCsvResultadoDTO;
import org.donatrack.controller.dto.Donantes.ContactoDTO;
import org.donatrack.controller.dto.Donantes.TipoDonante;
import org.donatrack.dominio.usuario.RolUsuario;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.donante.DonanteJuridico;
import org.donatrack.dominio.donante.DonantePersona;
import org.donatrack.dominio.usuario.DatosUsuario;
import org.donatrack.dominio.usuario.organizacion.Organizacion;
import org.donatrack.dominio.usuario.persona.Persona;
import org.donatrack.dominio.usuario.persona.TipoDocumento;
import org.donatrack.repository.DonantesRepository;
import org.donatrack.service.excepciones.DonanteYaRegistradoException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.donatrack.controller.dto.Usuarios.CrearUsuarioDTO;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.context.annotation.Lazy;
import org.donatrack.integracion.DestinatarioResolver;
import org.donatrack.integracion.KeycloakUserClient;
import org.donatrack.integracion.NotificacionesClient;
import org.springframework.beans.factory.annotation.Value;

@Service
public class DonantesService {

    private DonantesRepository donantesRepository;
    private UsuariosService usuariosService;

    private final ImportacionDonantesService importacionDonantesService;
    private final KeycloakUserClient keycloakUserClient;
    private final NotificacionesClient notificacionesClient;
    private final DestinatarioResolver destinatarioResolver;
    private final String frontendUrl;
    private final boolean enviarMailsImportacion;

    public DonantesService(DonantesRepository donantesRepository, UsuariosService usuariosService,
                           @Lazy ImportacionDonantesService importacionDonantesService,
                           KeycloakUserClient keycloakUserClient,
                           NotificacionesClient notificacionesClient,
                           DestinatarioResolver destinatarioResolver,
                           @Value("${donatrack.frontend.url:http://localhost:3000}") String frontendUrl,
                           @Value("${donaciones.importacion.enviar-mails:true}") boolean enviarMailsImportacion) {
        this.donantesRepository = donantesRepository;
        this.usuariosService = usuariosService;
        this.importacionDonantesService = importacionDonantesService;
        this.keycloakUserClient = keycloakUserClient;
        this.notificacionesClient = notificacionesClient;
        this.destinatarioResolver = destinatarioResolver;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
        this.enviarMailsImportacion = enviarMailsImportacion;
    }

    public List<Donante> obtenerDonantes() {
        return donantesRepository.findAll();
    }

    public Optional<Donante> obtenerDonantePorId(Long id) {
        return donantesRepository.findById(id);
    }

    @Transactional
    public Donante registrarDonante(CrearDonanteDTO nuevoDonante) {
        return registrar(nuevoDonante, true, true);
    }

    /**
     * Alta desde la importación masiva por CSV. El import ya resolvió los duplicados con su índice por
     * email, así que no se repite la búsqueda (recorre todos los donantes y con 20.000 filas no termina).
     * Con {@code donaciones.importacion.enviar-mails=false} no se manda el mail de bienvenida, para no
     * agotar el cupo del proveedor: esos donantes no reciben su contraseña temporal.
     */
    @Transactional
    public Donante registrarDonanteImportado(CrearDonanteDTO nuevoDonante) {
        return registrar(nuevoDonante, false, enviarMailsImportacion);
    }

    private Donante registrar(CrearDonanteDTO nuevoDonante, boolean verificarDuplicado, boolean enviarBienvenida) {
        boolean usuarioNuevo = nuevoDonante.getUsuarioId() == null;
        String keycloakUserId = null;
        String email = null;
        String contrasenaTemporal = null;
        if (usuarioNuevo) {
            email = emailDe(nuevoDonante);
            contrasenaTemporal = nuevoDonante.getContrasenaTemporal();
            // Si no llegó una contraseña temporal (siempre pasa en el CSV), se genera una aleatoria.
            // En los dos casos viaja en el mail de bienvenida junto con el usuario.
            if (contrasenaTemporal == null || contrasenaTemporal.isBlank()) {
                contrasenaTemporal = generarContrasenaTemporal();
            }
            validarCuentaNueva(email, contrasenaTemporal);
            if (verificarDuplicado && buscarPorEmail(email).isPresent()) {
                throw new IllegalArgumentException("Ya existe un donante registrado con ese correo.");
            }
            keycloakUserId = keycloakUserClient.crearDonante(email,
                    nuevoDonante.getNombre() == null ? nuevoDonante.getRazonSocial() : nuevoDonante.getNombre(),
                    nuevoDonante.getApellido(), contrasenaTemporal);
        }
        try {
            Donante guardado = crearYGuardar(nuevoDonante, keycloakUserId);
            if (usuarioNuevo && enviarBienvenida) {
                notificacionesClient.enviar(destinatarioResolver.paraDonante(guardado,
                        mensajeDeBienvenida(email, contrasenaTemporal)));
            }
            return guardado;
        } catch (RuntimeException exception) {
            if (usuarioNuevo) keycloakUserClient.eliminarCuenta(keycloakUserId);
            throw exception;
        }
    }

    /**
     * Alta de quien inició sesión con una cuenta que ya existe en Keycloak (por ejemplo, entrando con
     * Google por primera vez) y todavía no es donante. A diferencia de {@link #registrarDonante}, no crea
     * otra cuenta en Keycloak ni genera contraseña: el donante queda vinculado al "sub" del token.
     * El email también sale del token (verificado por Keycloak), no de lo que mande el cliente.
     */
    @Transactional
    public Donante registrarDonanteConIdentidad(CrearDonanteDTO nuevoDonante, String keycloakUserId,
                                                String emailVerificado) {
        if (emailVerificado == null || emailVerificado.isBlank()) {
            throw new IllegalArgumentException("La cuenta no tiene un email verificado.");
        }
        if (nuevoDonante.getTipo() == null) {
            throw new IllegalArgumentException("Falta el tipo de donante (HUMANA o JURIDICA).");
        }
        // Si ya está vinculado (o se puede vincular por email a un donante importado) no se duplica.
        if (obtenerPorIdentidad(keycloakUserId, emailVerificado).isPresent()) {
            throw new DonanteYaRegistradoException("Esta cuenta ya tiene un donante registrado.");
        }
        if (buscarPorEmail(emailVerificado).isPresent()) {
            throw new DonanteYaRegistradoException("Ya existe un donante con ese correo vinculado a otra cuenta.");
        }
        nuevoDonante.setUsuarioId(null);
        nuevoDonante.setContrasenaTemporal(null);
        nuevoDonante.setTipoUsuario(nuevoDonante.getTipo() == TipoDonante.HUMANA
                ? RolUsuario.PERSONA
                : RolUsuario.ORGANIZACION);
        nuevoDonante.setContactoDTOPredeterminado(new ContactoDTO("MAIL", emailVerificado.trim().toLowerCase()));

        Donante guardado = crearYGuardar(nuevoDonante, keycloakUserId);
        notificacionesClient.enviar(destinatarioResolver.paraDonante(guardado,
                "Bienvenido a DonaTrack. Tu perfil de donante ya está listo: ingresá en " + frontendUrl
                        + "/login con tu cuenta de Google."));
        return guardado;
    }

    private Donante crearYGuardar(CrearDonanteDTO nuevoDonante, String keycloakUserId) {
        DatosUsuario datosUsuario;
        Long id = nuevoDonante.getUsuarioId();
        if (id != null) {
            datosUsuario = usuariosService.obtenerUsuarioPorId(id);
            if (datosUsuario == null) throw new IllegalArgumentException("El usuario con ID " + id + " no existe.");
        } else {
            datosUsuario = registrarNuevoUsuarioParaDonante(nuevoDonante);
        }
        Donante donante = switch (nuevoDonante.getTipo()) {
            case JURIDICA -> new DonanteJuridico(datosUsuario, nuevoDonante.getTipoPersonaJuridica(), nuevoDonante.getRubro());
            case HUMANA -> new DonantePersona(datosUsuario);
        };
        // Sin este vínculo el donante no se puede identificar cuando inicia sesión.
        donante.setKeycloakUserId(keycloakUserId);
        return donantesRepository.save(donante);
    }

    /**
     * Donante asociado a una cuenta de Keycloak. Si todavía no está vinculado (por ejemplo, un donante
     * importado por CSV que entra por primera vez con Google), se vincula por email, pero solo cuando
     * Keycloak informa ese email como verificado y el donante no está vinculado a otra cuenta.
     */
    @Transactional
    public Optional<Donante> obtenerPorIdentidad(String keycloakUserId, String emailVerificado) {
        Optional<Donante> vinculado = donantesRepository.findByKeycloakUserId(keycloakUserId);
        if (vinculado.isPresent() || emailVerificado == null) {
            return vinculado;
        }
        return buscarPorEmail(emailVerificado)
                .filter(donante -> donante.getKeycloakUserId() == null)
                .map(donante -> {
                    donante.setKeycloakUserId(keycloakUserId);
                    return donantesRepository.save(donante);
                });
    }

    // por ahora es simple pero guardarDonante implicará varios chequeos y demás
    public Donante guardarDonante(Donante donante) {
        return donantesRepository.save(donante);
    }

    /** Alias de guardarDonante que respeta el nombre "actualizarDonante" del diagrama. */
    public Donante actualizarDonante(Donante donante) {
        return guardarDonante(donante);
    }

    @Transactional
    public Donante actualizarDonante(Long id, ActualizarDonanteDTO datosActualizacion) {
        Donante donante = donantesRepository.findById(id).orElse(null);
        if (donante == null) {
            return null;
        }
        DatosUsuario usuario = donante.getDatosUsuario();

        if (usuario instanceof Persona persona) {
            if (datosActualizacion.getTipoPersonaJuridica() != null
                    || datosActualizacion.getRubro() != null
                    || datosActualizacion.getRazonSocial() != null
                    || datosActualizacion.getCuit() != null) {
                throw new IllegalArgumentException("Los campos de organización no corresponden a un donante humano.");
            }
            if (datosActualizacion.getNombre() != null) {
                persona.setNombre(datosActualizacion.getNombre());
            }
            if (datosActualizacion.getApellido() != null) {
                persona.setApellido(datosActualizacion.getApellido());
            }
            if (datosActualizacion.getEdad() != null) {
                persona.setEdad(datosActualizacion.getEdad());
            }
            if (datosActualizacion.getNumeroDocumento() != null || datosActualizacion.getTipoDocumento() != null) {
                // Si solo cambia uno de los dos datos, el otro se conserva.
                TipoDocumento tipo = datosActualizacion.getTipoDocumento() != null
                        ? datosActualizacion.getTipoDocumento()
                        : persona.getTipoDocumento();
                String numero = datosActualizacion.getNumeroDocumento() != null
                        ? datosActualizacion.getNumeroDocumento()
                        : persona.getNumeroDocumento();
                TipoDocumento tipoEfectivo = tipo == null ? TipoDocumento.DNI : tipo;
                persona.setDocumento(tipoEfectivo, tipoEfectivo.normalizar(numero));
            }
            if (datosActualizacion.getGenero() != null) {
                persona.setGenero(datosActualizacion.getGenero());
            }
            if (datosActualizacion.getDireccion() != null) {
                persona.setDireccion(datosActualizacion.getDireccion());
            }
            if (datosActualizacion.getContactoPredeterminado() != null) {
                persona.setContactoPredeterminado(contactoDesde(datosActualizacion.getContactoPredeterminado()));
            }
        } else if (usuario instanceof Organizacion organizacion) {
            if (datosActualizacion.getNombre() != null
                    || datosActualizacion.getApellido() != null
                    || datosActualizacion.getEdad() != null
                    || datosActualizacion.getTipoDocumento() != null
                    || datosActualizacion.getNumeroDocumento() != null
                    || datosActualizacion.getGenero() != null
                    || datosActualizacion.getDireccion() != null
                    || datosActualizacion.getContactoPredeterminado() != null) {
                throw new IllegalArgumentException("Los campos de persona no corresponden a un donante jurídico.");
            }
            if (datosActualizacion.getRazonSocial() != null) {
                organizacion.setRazonSocial(datosActualizacion.getRazonSocial());
            }
            if (datosActualizacion.getCuit() != null) {
                organizacion.setCuit(datosActualizacion.getCuit());
            }
        } else {
            throw new IllegalArgumentException("El donante no tiene un tipo de usuario compatible.");
        }

        if (datosActualizacion.getContactos() != null) {
            usuario.getContactos().clear();
            for (ContactoDTO contacto : datosActualizacion.getContactos()) {
                usuario.agregarContacto(contactoDesde(contacto));
            }
        }

        if (donante instanceof DonanteJuridico donanteJuridico) {
            if (datosActualizacion.getTipoPersonaJuridica() != null) {
                donanteJuridico.setTipoPersonaJuridica(datosActualizacion.getTipoPersonaJuridica());
            }
            if (datosActualizacion.getRubro() != null) {
                donanteJuridico.setRubro(datosActualizacion.getRubro());
            }
        } else if (!(donante instanceof DonantePersona)) {
            throw new IllegalArgumentException("Tipo de donante no compatible.");
        }

        usuariosService.guardarUsuario(usuario);
        return donantesRepository.save(donante);
    }

    private Contacto contactoDesde(ContactoDTO contactoDTO) {
        if (contactoDTO == null) {
            throw new IllegalArgumentException("Los contactos no pueden ser nulos.");
        }
        return new Contacto(contactoDTO.getMedio(), contactoDTO.getValor());
    }

    public ImportacionCsvResultadoDTO importarDonantesMasivo(MultipartFile archivo) {
        return importacionDonantesService.generarDonantesDesdeCSV(archivo);
    }

    /** Arranca la importación en segundo plano; el estado se consulta con consultarImportacion(id). */
    public ImportacionCsvResultadoDTO iniciarImportacion(MultipartFile archivo) {
        return importacionDonantesService.iniciarImportacion(archivo);
    }

    public Optional<ImportacionCsvResultadoDTO> consultarImportacion(String id) {
        return importacionDonantesService.consultarImportacion(id);
    }

    /**
     * Índice email (normalizado) -> Donante, construido en una sola pasada. Lo usa la
     * importación masiva por CSV para resolver el upsert por email en O(1) por fila,
     * evitando un escaneo lineal por cada registro del archivo.
     */
    @Transactional(readOnly = true) // la importación corre en otro hilo, sin la sesión abierta de la request
    public Map<String, Donante> indexarPorEmail() {
        Map<String, Donante> indice = new HashMap<>();
        for (Donante donante : donantesRepository.findAll()) {
            String email = emailDe(donante.getDatosUsuario());
            if (email != null) {
                indice.putIfAbsent(email, donante);
            }
        }
        return indice;
    }

    public Optional<Donante> buscarPorEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        String normalizado = email.trim().toLowerCase();
        return donantesRepository.findAll().stream()
                .filter(d -> normalizado.equals(emailDe(d.getDatosUsuario())))
                .findFirst();
    }

    /**
     * Devuelve el email de un usuario en minúsculas, buscándolo entre sus contactos (medio
     * "MAIL") y, para personas humanas, en su contacto predeterminado. {@code null} si no tiene.
     */
    public static String emailDe(DatosUsuario datos) {
        if (datos == null) {
            return null;
        }
        if (datos.getContactos() != null) {
            for (Contacto contacto : datos.getContactos()) {
                if (esEmail(contacto)) {
                    return contacto.getValor().trim().toLowerCase();
                }
            }
        }
        if (datos instanceof Persona persona && esEmail(persona.getContactoPredeterminado())) {
            return persona.getContactoPredeterminado().getValor().trim().toLowerCase();
        }
        return null;
    }

    private static boolean esEmail(Contacto contacto) {
        return contacto != null
                && contacto.getValor() != null
                && "MAIL".equalsIgnoreCase(contacto.getMedio());
    }

    public List<Donante> buscarDonantes(String q) {
        if (q == null || q.isBlank()) {
            return obtenerDonantes();
        }
        String termino = q.trim().toLowerCase();
        List<Donante> encontrados = new ArrayList<>();
        for (Donante donante : donantesRepository.findAll()) {
            if (coincide(donante.getDatosUsuario(), termino)) {
                encontrados.add(donante);
                if (encontrados.size() == 20) {
                    break;
                }
            }
        }
        return encontrados;
    }

    private static boolean coincide(DatosUsuario datos, String termino) {
        List<String> campos = new ArrayList<>();
        if (datos instanceof Persona persona) {
            campos.add(persona.getNombre());
            campos.add(persona.getApellido());
            campos.add(persona.getNumeroDocumento());
            campos.add(((persona.getNombre() == null ? "" : persona.getNombre()) + " "
                    + (persona.getApellido() == null ? "" : persona.getApellido())).trim());
        } else if (datos instanceof Organizacion organizacion) {
            campos.add(organizacion.getRazonSocial());
            campos.add(organizacion.getCuit());
        }
        campos.add(emailDe(datos));
        return campos.stream().anyMatch(c -> c != null && c.toLowerCase().contains(termino));
    }

    public void eliminarDonante(Long id) {
        donantesRepository.deleteById(id);
    }

    /** Alias de eliminarDonante que respeta el nombre "darBajaDonante" del diagrama. */
    public void darBajaDonante(Long id) {
        eliminarDonante(id);
    }

    private DatosUsuario registrarNuevoUsuarioParaDonante(CrearDonanteDTO nuevoDonante) {
        CrearUsuarioDTO crearUsuarioDTO = new CrearUsuarioDTO(nuevoDonante);
        return usuariosService.registrarUsuario(crearUsuarioDTO);        
    }

    private static String emailDe(CrearDonanteDTO donante) {
        return donante.getContactoDTOPredeterminado() == null
                ? null
                : donante.getContactoDTOPredeterminado().getValor();
    }

    /** Mail de alta: lleva el usuario (el correo) y la contraseña temporal con la que se creó la cuenta. */
    String mensajeDeBienvenida(String usuario, String contrasenaTemporal) {
        return "¡Bienvenido/a a DonaTrack! Ya podés ingresar en " + frontendUrl + "/login con estos datos. "
                + "Usuario: " + usuario + " · Contraseña temporal: " + contrasenaTemporal + ". "
                + "En el primer ingreso se te va a pedir que la cambies.";
    }

    private static final String ALFABETO_CONTRASENA = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom ALEATORIO = new SecureRandom();

    static String generarContrasenaTemporal() {
        StringBuilder contrasena = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            contrasena.append(ALFABETO_CONTRASENA.charAt(ALEATORIO.nextInt(ALFABETO_CONTRASENA.length())));
        }
        return contrasena.toString();
    }

    private static void validarCuentaNueva(String email, String contrasenaTemporal) {
        if (email == null || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("El correo de contacto no es válido.");
        }
        if (contrasenaTemporal == null || contrasenaTemporal.length() < 8) {
            throw new IllegalArgumentException("La contraseña temporal debe tener al menos 8 caracteres.");
        }
    }

}
