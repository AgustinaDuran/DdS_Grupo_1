package org.donatrack.controller.dto.Usuarios;

import org.donatrack.dominio.usuario.persona.TipoDocumento;
import com.fasterxml.jackson.annotation.JsonAlias;
import org.donatrack.controller.dto.Donantes.ContactoDTO;
import org.donatrack.controller.dto.Donantes.CrearDonanteDTO;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.usuario.RolUsuario;

public class CrearUsuarioDTO {
    

     // Campos Persona:
    private String nombre;
    private String apellido;
    private Integer edad;
    private TipoDocumento tipoDocumento;
    private String numeroDocumento;
    private String genero;
    private String direccion;
    private ContactoDTO contactoPredeterminado;

    //Campos Organizacion:

    private String razonSocial;
    private String cuit;

    
    private RolUsuario rolUsuario;

    public CrearUsuarioDTO(CrearDonanteDTO crearDonanteDTO) {
        System.out.println("Creando CrearUsuarioDTO a partir de CrearDonanteDTO: " + crearDonanteDTO);
        this.rolUsuario = crearDonanteDTO.getTipoUsuario();

        if (rolUsuario == RolUsuario.PERSONA) {
            this.nombre = crearDonanteDTO.getNombre();
            this.apellido = crearDonanteDTO.getApellido();
            this.edad = crearDonanteDTO.getEdad();
            this.tipoDocumento = crearDonanteDTO.getTipoDocumento();
            this.numeroDocumento = crearDonanteDTO.getNumeroDocumento();
            this.genero = crearDonanteDTO.getGenero();
            this.direccion = crearDonanteDTO.getDireccion();
        } else {
            this.razonSocial = crearDonanteDTO.getRazonSocial();
            this.cuit = crearDonanteDTO.getCuit();
        }

        // El medio de contacto (email obligatorio) aplica a ambos tipos de donante.
        this.contactoPredeterminado = crearDonanteDTO.getContactoDTOPredeterminado();
    
    }

    public CrearUsuarioDTO() {
    }

    public String getNombre() {
        return nombre;
    }
    public void setNombre(String nombre) {
        this.nombre = nombre;
    }
    public String getApellido() {
        return apellido;
    }
    public void setApellido(String apellido) {
        this.apellido = apellido;
    }
    public Integer getEdad() {
        return edad;
    }
    public void setEdad(Integer edad) {
        this.edad = edad;
    }
    public TipoDocumento getTipoDocumento() {
        return tipoDocumento;
    }
    public void setTipoDocumento(TipoDocumento tipoDocumento) {
        this.tipoDocumento = tipoDocumento;
    }
    public String getNumeroDocumento() {
        return numeroDocumento;
    }
    // Se sigue aceptando "dni" (nombre anterior del campo) para no romper clientes existentes.
    @JsonAlias("dni")
    public void setNumeroDocumento(String numeroDocumento) {
        this.numeroDocumento = numeroDocumento;
    }
    public String getGenero() {
        return genero;
    }
    public void setGenero(String genero) {
        this.genero = genero;
    }
    public String getDireccion() {
        return direccion;
    }
    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }
    public ContactoDTO getContactoDTOPredeterminado() {
        return contactoPredeterminado;
    }
    public void setContactoDTOPredeterminado(ContactoDTO contactoPredeterminado) {
        this.contactoPredeterminado = contactoPredeterminado;
    }
    public String getRazonSocial() {
        return razonSocial;
    }
    public void setRazonSocial(String razonSocial) {
        this.razonSocial = razonSocial;
    }
    public String getCuit() {
        return cuit;
    }
    public void setCuit(String cuit) {
        this.cuit = cuit;
    }
    public RolUsuario getRolUsuario() {
        return rolUsuario;
    }
    public void setRolUsuario(RolUsuario rolUsuario) {
        this.rolUsuario = rolUsuario;
    }

}
