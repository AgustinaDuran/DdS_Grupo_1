package org.donatrack.model;

public class MisionCompletitud extends Mision {
   
   private Integer cantidadSubcategoriasDistintasRequeridas;

    public MisionCompletitud(String descripcion, Insignia insignia, Integer cantidadSubcategoriasDistintasRequeridas) {
        super(descripcion, insignia);
        this.cantidadSubcategoriasDistintasRequeridas = cantidadSubcategoriasDistintasRequeridas;
    }

    @Override
    public Boolean EstaCumplidaPor(DonanteIncentivos donante) {
        return donante.CalcularSubcategoriasDistintas() >= cantidadSubcategoriasDistintasRequeridas;
    }

    @Override
    public Integer GetProgresoActual(DonanteIncentivos donante) {
        return donante.CalcularSubcategoriasDistintas();
    }

    @Override
        public Integer GetObjetivoAsignado() {
        return this.cantidadSubcategoriasDistintasRequeridas;
    }
}
