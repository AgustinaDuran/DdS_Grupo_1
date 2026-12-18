package org.donatrack.dominio.donacion;
import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.List;
import org.donatrack.dominio.bien.TipoUnidad;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import jakarta.persistence.*;

@Entity
@Table(name = "estados_donacion")
@Inheritance(strategy = InheritanceType.JOINED)
public abstract class EstadoDonacion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private LocalDateTime fechaIngresoEstado;

    @Enumerated(EnumType.STRING)
    protected TipoEstado estado;

    @Transient 
    protected List<TipoEstado> estadosValidos;

    public EstadoDonacion(){
        this.estadosValidos = new ArrayList<>();
        setDate();
    }


    public TipoEstado getEstado() {
        return estado;
    }

    public LocalDateTime getDate(){
        return fechaIngresoEstado;
    }

    public void setDate(){
        fechaIngresoEstado= LocalDateTime.now();
    }

    public void siguiente(Donacion d){
        throw new RuntimeException("Este estado no posee un estado siguiente");
    }

    public void siguiente(Donacion d, EntidadBeneficiaria entidad){
        throw new RuntimeException("Este estado no posee un estado siguiente");
    }
    

    public void falloEnEstado(Donacion d){
        throw new RuntimeException("No posee un fallo de estado");
    }

    public void falloEnEstado(Donacion d, String justificacion){
        throw new RuntimeException("No posee un fallo de estado");
    }

    public Boolean esEstadoValido(TipoEstado nuevoEstado){
        return this.estadosValidos.contains(nuevoEstado);
    }

   

}
