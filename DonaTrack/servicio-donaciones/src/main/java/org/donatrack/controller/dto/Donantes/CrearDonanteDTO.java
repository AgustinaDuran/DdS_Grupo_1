package org.donatrack.controller.dto.Donantes;

import org.donatrack.dominio.usuario.persona.TipoDocumento;
import org.donatrack.dominio.donante.TipoPersonaJuridica;
import org.donatrack.dominio.usuario.RolUsuario;
import org.donatrack.dominio.contacto.Contacto;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

public class CrearDonanteDTO {

    private TipoDonante tipo;

    // Campos Donante Juridico:
    private TipoPersonaJuridica tipoPersonaJuridica;
    private String rubro;

    private Long usuarioId;
    private String contrasenaTemporal;

    // Campos CrearUsuarioDTO
    private RolUsuario tipoUsuario;
    private List<ContactoDTO> contactos;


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

    public CrearDonanteDTO() {
    }

    public TipoDonante getTipo() {
        return tipo;
    }
    public void setTipo(TipoDonante tipo) {
        this.tipo = tipo;
    }
    public TipoPersonaJuridica getTipoPersonaJuridica() {
        return tipoPersonaJuridica;
    }
    public void setTipoPersonaJuridica(TipoPersonaJuridica tipoPersonaJuridica) {
        this.tipoPersonaJuridica = tipoPersonaJuridica;
    }
    public String getRubro() {
        return rubro;
    }
    public void setRubro(String rubro) {
        this.rubro = rubro;
    }
    public Long getUsuarioId() {
        return usuarioId;
    }
    public void setUsuarioId(Long usuarioId) {
        this.usuarioId = usuarioId;
    }
    public String getContrasenaTemporal() {
        return contrasenaTemporal;
    }
    public void setContrasenaTemporal(String contrasenaTemporal) {
        this.contrasenaTemporal = contrasenaTemporal;
    }
    public RolUsuario getTipoUsuario() {
        return tipoUsuario;
    }
    public void setTipoUsuario(RolUsuario tipoUsuario) {
        this.tipoUsuario = tipoUsuario;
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
    // En el JSON se llama "contactoPredeterminado"; se sigue aceptando el nombre viejo
    // "contactoDTOPredeterminado" para no romper clientes existentes (colección de Postman).
    @JsonProperty("contactoPredeterminado")
    @JsonAlias("contactoDTOPredeterminado")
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
    


}
