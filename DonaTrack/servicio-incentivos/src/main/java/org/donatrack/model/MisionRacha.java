package org.donatrack.model;

import java.time.YearMonth;

public class MisionRacha extends Mision {
   
   private Integer mesesConsecutivosRequeridos;
   
   public MisionRacha(String descripcion, Insignia insignia, Integer mesesConsecutivosRequeridos) {
        super(descripcion, insignia);
        this.mesesConsecutivosRequeridos = mesesConsecutivosRequeridos;
    }

    @Override
    public Boolean EstaCumplidaPor(DonanteIncentivos donante) {
        return donante.CalcularRachaActual() >= mesesConsecutivosRequeridos;
    }

    Boolean EstaCumplidaPor(DonanteIncentivos donante, YearMonth mesEvaluacion) {
        return donante.CalcularRachaActual(mesEvaluacion) >= mesesConsecutivosRequeridos;
    }
    
    @Override
    public Integer GetProgresoActual(DonanteIncentivos donante) {
        return donante.CalcularRachaActual();
    }

    @Override
        public Integer GetObjetivoAsignado() {
        return this.mesesConsecutivosRequeridos;
    }   
}
