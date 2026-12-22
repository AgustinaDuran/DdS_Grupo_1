package org.donatrack.dominio.usuario.persona;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.usuario.DatosUsuario;



import jakarta.persistence.*;

@Entity
@Table(name = "personas")
public class Persona extends DatosUsuario {

    private String nombre;
    private String apellido;
    private Integer edad;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_documento")
    private TipoDocumento tipoDocumento;
    // La columna conserva el nombre "dni" para no perder los documentos ya cargados.
    @Column(name = "dni")
    private String numeroDocumento;
    private String genero;
    private String direccion;
    @ManyToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "contacto_predeterminado_id")
    private Contacto contactoPredeterminado;

    protected Persona() {
    }

    public Persona(String nombre, String apellido, Contacto contactoPredeterminado) {
        this(nombre, apellido, null, null, null, null, contactoPredeterminado);
    }

    /** Persona identificada con DNI. */
    public Persona(String nombre, String apellido, Integer edad, String dni, String genero, String direccion, Contacto contactoPredeterminado) {
        this(nombre, apellido, edad, TipoDocumento.DNI, dni, genero, direccion, contactoPredeterminado);
    }

    public Persona(String nombre, String apellido, Integer edad, TipoDocumento tipoDocumento, String numeroDocumento,
                   String genero, String direccion, Contacto contactoPredeterminado) {
        this.nombre = nombre;
        this.apellido = apellido;
        this.edad = edad;
        if (numeroDocumento != null) {
            setDocumento(tipoDocumento, numeroDocumento);
        }
        this.genero = genero;
        this.direccion = direccion;
        this.contactoPredeterminado = contactoPredeterminado;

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

    /** Las personas cargadas antes de existir el tipo de documento se identificaban con DNI. */
    public TipoDocumento getTipoDocumento() {
        return tipoDocumento == null && numeroDocumento != null ? TipoDocumento.DNI : tipoDocumento;
    }

    public String getNumeroDocumento() {
        return numeroDocumento;
    }

    /** Sin tipo se asume DNI. */
    public void setDocumento(TipoDocumento tipoDocumento, String numeroDocumento) {
        this.tipoDocumento = tipoDocumento == null ? TipoDocumento.DNI : tipoDocumento;
        this.numeroDocumento = numeroDocumento;
    }

    public String getGenero() {
        return genero;
    }

    public void setGenero(String genero) {
        this.genero = genero;
    }

    public String getDireccion(){
        return direccion;
    }

    public void setDireccion(String direccion){
        this.direccion = direccion;
    }

    public Contacto getContactoPredeterminado() {
        return contactoPredeterminado;
    }

    public void setContactoPredeterminado(Contacto contactoPredeterminado) {
        this.contactoPredeterminado = contactoPredeterminado;
    }

}
