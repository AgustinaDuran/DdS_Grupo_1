package org.donatrack.dominio.donacion;

import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.bien.Bien;
import org.donatrack.dominio.bien.BienEstado;
import org.donatrack.dominio.bien.BienMediblePerecedero;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


@Entity
@Table(name = "donaciones_segmentadas")
public class Donacion {
    //para concurrencia
    @Version 
    private Long version;

    private String descripcion;
    @ManyToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "estado_actual_id")
    private EstadoDonacion estadoDonacion;
    
    @ElementCollection
    @CollectionTable(name = "donacion_items", joinColumns = @JoinColumn(name = "donacion_id"))
    private List<ItemBien> itemBienes;
    private LocalDateTime fechaIngreso;
    private String fotoEntrega;
    @OneToMany(cascade = CascadeType.ALL)
    @JoinTable(name = "donacion_historial_estados",
            joinColumns = @JoinColumn(name = "donacion_id"),
            inverseJoinColumns = @JoinColumn(name = "estado_id"))
    private List<EstadoDonacion> historialEstadoDonacion = new ArrayList<>();

    @ManyToOne
    @JoinColumn(name = "donante_id")
    private Donante donante;

    @ManyToOne
    @JoinColumn(name = "subcategoria_id")
    private Subcategoria subcategoria;

    @ManyToOne
    @JoinColumn(name = "entidad_beneficiaria_id")
    private EntidadBeneficiaria entidadAEntregar;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Código público de seguimiento (ver CodigoSeguimiento). Las donaciones anteriores a esta
    // columna lo reciben al arrancar el servicio (CodigoSeguimientoInicializador).
    @Column(name = "codigo_seguimiento", unique = true, length = 12)
    private String codigoSeguimiento;

    protected Donacion() {
        this.itemBienes = new ArrayList<>();
    }

    public Donacion(Donante donante, List<ItemBien> itemBienes) {
        this.donante = donante;
        this.itemBienes = itemBienes;
    }

    public Donacion(Donante donante, ItemBien itemBien, Subcategoria subcategoria) {
        this.donante = donante;
        this.itemBienes = new ArrayList<>();
        this.itemBienes.add(itemBien);
        this.subcategoria = subcategoria;
        setEstadoDonacion(new EstadoEnDeposito());
        fechaIngreso = LocalDateTime.now();
    }


    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCodigoSeguimiento() {
        return codigoSeguimiento;
    }

    /** Asigna un código si todavía no tiene. Corre solo al insertar la donación. */
    @PrePersist
    public void asignarCodigoSeguimiento() {
        if (codigoSeguimiento == null) {
            codigoSeguimiento = CodigoSeguimiento.generar();
        }
    }

    public EntidadBeneficiaria getEntidadAEntregar() {
        return entidadAEntregar;
    }

    public void setEntidadAEntregar(EntidadBeneficiaria entidadAEntregar) {
        this.entidadAEntregar = entidadAEntregar;
    }

    public List<ItemBien> getItemBienes() {
        return itemBienes;
    }

    public void agregarItemBien(ItemBien itemBien) {
        itemBienes.add(itemBien);
    }

    public String getDescripcion() {
        return descripcion;
    }

    public EstadoDonacion getEstadoDonacion() {
        return estadoDonacion;
    }

    public void setEstadoDonacion(EstadoDonacion estadoDonacion) {
        this.estadoDonacion = estadoDonacion;
        agregarListaEstadoDonacion(estadoDonacion);
    }

    public Subcategoria getSubcategoria() {
        return subcategoria;
    }

    public void setSubcategoria(Subcategoria subcategoria) {
        this.subcategoria = subcategoria;
    }

    public int getCantidadTotal() {
        int total = 0;
        for (ItemBien item : itemBienes) {
            total += item.getCantidad();
        }
        return total;
    }

    public Donante getDonante() {
        return donante;
    }

    public void setDonante(Donante donante) {
        this.donante = donante;
    }

    public LocalDateTime getFechaIngreso() {
        return fechaIngreso;
    }

    public String getFotoEntrega() {
        return fotoEntrega;
    }

    public void setFotoEntrega(String foto) {
        fotoEntrega = foto;
    }

    public void siguiente(){
        estadoDonacion.siguiente(this);
    }
    public void siguiente(EntidadBeneficiaria entidad){
        estadoDonacion.siguiente(this, entidad);
    }

    public void falloEnEstado(){
        estadoDonacion.falloEnEstado(this);
    }

    public void falloEnEstado(String justificacion){
        estadoDonacion.falloEnEstado(this, justificacion);
    }

    public Boolean esEstadoValido(TipoEstado nuevoEstado){
        return this.estadoDonacion.esEstadoValido(nuevoEstado);
    }


    public void agregarListaEstadoDonacion(EstadoDonacion estadoObtenido) {
        this.historialEstadoDonacion.add(estadoObtenido);
    }

    public List<EstadoDonacion> getHistorialEstados() {
        return historialEstadoDonacion;
    }

    public List<Donacion> segmentarDonacion() {
        return segmentarItems(donante, itemBienes);
    }

    static List<Donacion> segmentarItems(Donante donante, List<ItemBien> itemBienes) {
        Map<CriterioSegmentacion, Donacion> donacionesPorCriterio = new LinkedHashMap<>();

        for (ItemBien itemBien : itemBienes) {
            Bien bien = itemBien.getBien();
            Subcategoria subcategoria = bien.getSubcategoria();
            Object claveSubcategoria = subcategoria == null || subcategoria.getId() == null
                    ? subcategoria
                    : subcategoria.getId();
            CriterioSegmentacion criterio = new CriterioSegmentacion(
                    claveSubcategoria,
                    vencimientoDe(bien),
                    estadoUsoDe(bien));
            Donacion donacion = donacionesPorCriterio.get(criterio);

            if (donacion == null) {
                donacion = new Donacion(donante, itemBien, subcategoria);
                donacionesPorCriterio.put(criterio, donacion);
            } else {
                donacion.agregarItemBien(itemBien);
            }
        }

        return new ArrayList<>(donacionesPorCriterio.values());
    }

    private static LocalDate vencimientoDe(Bien bien) {
        return bien instanceof BienMediblePerecedero perecedero
                ? perecedero.getFechaVencimiento()
                : null;
    }

    private static Boolean estadoUsoDe(Bien bien) {
        return bien instanceof BienEstado bienEstado
                ? bienEstado.getEstadoUso()
                : null;
    }

    private record CriterioSegmentacion(
            Object subcategoria,
            LocalDate fechaVencimiento,
            Boolean estadoUso) {
    }

}
