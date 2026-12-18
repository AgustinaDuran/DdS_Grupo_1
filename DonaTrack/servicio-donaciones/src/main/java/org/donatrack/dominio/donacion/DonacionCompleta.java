package org.donatrack.dominio.donacion;

import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.donante.Donante;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;


@Entity
@Table(name = "donaciones_completas")
public class DonacionCompleta {

    private String descripcion;   
    @ElementCollection
    @CollectionTable(name = "donacion_completa_items", joinColumns = @JoinColumn(name = "donacion_completa_id"))
    private List<ItemBien> itemBienes;
    private LocalDateTime fechaIngreso;

    @ManyToOne
    @JoinColumn(name = "donante_id")
    private Donante donante;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    protected DonacionCompleta() {
        this.itemBienes = new ArrayList<>();
    }

    public DonacionCompleta(Donante donante, List<ItemBien> itemBienes, String descripcion) {
        this.donante = donante;
        this.itemBienes = itemBienes;
        this.descripcion = descripcion;
        fechaIngreso = LocalDateTime.now();
    }

    public Long getId() {
        return id;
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


    public List<Donacion> segmentarDonacion() {
        return Donacion.segmentarItems(donante, itemBienes);
    }
}
