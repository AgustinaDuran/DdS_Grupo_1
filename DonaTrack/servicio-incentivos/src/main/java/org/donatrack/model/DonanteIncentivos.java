package org.donatrack.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import jakarta.persistence.*;

@Entity
@Table(name = "donantes_incentivos")
public class DonanteIncentivos {
    @Id
    @Column(name = "nombre_usuario")
    private String identificador;

    @Column(name = "nombre_visible")
    private String nombreUsuario;

    @OneToMany(cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @JoinColumn(name = "donante_id")
    private List<DonacionRegistrada> donaciones = new ArrayList<>();

    @Transient // no guardar
    private CategoriaDonante categoriaActual;
    
    private String nombreCategoriaActual;

    private Integer totalDonaciones;
    private Integer impactoAcumulado; // cantidad total de bienes donados

    @ManyToMany
    private List<Insignia> insigniasGanadas = new ArrayList<>();

    public DonanteIncentivos() {}

    public DonanteIncentivos(String nombreUsuario) {
        this(nombreUsuario, nombreUsuario);
    }

    public DonanteIncentivos(String identificador, String nombreUsuario) {
        this.identificador = identificador;
        this.nombreUsuario = nombreUsuario;
        this.categoriaActual = new Colaborador();
        this.nombreCategoriaActual = this.categoriaActual.GetNombre();
        this.totalDonaciones = 0;
        this.impactoAcumulado = 0;
    }

    public ResultadoActividad RegistrarActividad(DonacionRegistrada nuevaDonacion) {
        AsegurarContadores(); //para no contar dos veces la donacion nueva
        
        this.donaciones.add(nuevaDonacion);
        this.totalDonaciones++;
        this.impactoAcumulado += nuevaDonacion.GetCantidadBienes();
        return EvaluarMisiones();
    }

    public ResultadoActividad ActualizarOrganizacionDonacion(Long donacionId, String organizacion) {
        if (donacionId == null || organizacion == null || organizacion.isBlank()) {
            return new ResultadoActividad(List.of(), null);
        }

        for (DonacionRegistrada donacion : donaciones) {
            if (donacionId.equals(donacion.GetDonacionId())) {
                if (organizacion.equals(donacion.GetOrganizacion())) {
                    return new ResultadoActividad(List.of(), null);
                }
                donacion.SetOrganizacion(organizacion);
                return EvaluarMisiones();
            }
        }
        return new ResultadoActividad(List.of(), null);
    }

    private ResultadoActividad EvaluarMisiones() {
        CategoriaDonante categoria = this.GetCategoriaActual();
        List<Mision> misionesRecienCumplidas = new ArrayList<>();

        for (Mision mision : categoria.GetMisionesDelNivel()) {
            if (mision.EstaCumplidaPor(this) && !YaTieneInsignia(mision.GetInsigniaOtorgada())) {
                this.GanarInsignia(mision.GetInsigniaOtorgada());
                misionesRecienCumplidas.add(mision);
            }
        }

        String nuevaCategoria = null;
        if (categoria.CompletoTodasLasMisiones(this)) {
            CategoriaDonante siguiente = categoria.GetSiguienteCategoria();
            if (siguiente != null) {
                this.categoriaActual = siguiente;
                this.nombreCategoriaActual = siguiente.GetNombre();
                nuevaCategoria = siguiente.GetNombre();
            }
        }
        return new ResultadoActividad(misionesRecienCumplidas, nuevaCategoria);
    }

    private void AsegurarContadores() {
        if (totalDonaciones == null || impactoAcumulado == null) {
            RecalcularContadores();
        }
    }

    private void RecalcularContadores() {
        int impacto = 0;
        for (DonacionRegistrada d : donaciones) {
            impacto += d.GetCantidadBienes();
        }
        this.totalDonaciones = donaciones.size();
        this.impactoAcumulado = impacto;
    }

    public Integer CalcularTotalDonaciones(){
        AsegurarContadores();
        return totalDonaciones;
    }

    public Integer CalcularSubcategoriasDistintas(){
        Set<String> subcategorias = new HashSet<>();
        for (DonacionRegistrada d : donaciones) {
            subcategorias.add(d.GetSubcategoria());
        }
        return subcategorias.size();
    }

    public Integer CalcularOrganizacionesAyudadas(){
        Set<String> organizaciones = new HashSet<>();

        for (DonacionRegistrada d : donaciones) {
            String organizacion = d.GetOrganizacion();
            if (organizacion != null && !organizacion.isBlank()) {
                organizaciones.add(organizacion);
            }
        }

        return organizaciones.size();
    }

    public Integer CalcularRachaActual(){
        return CalcularRachaActual(YearMonth.now());
    }

    Integer CalcularRachaActual(YearMonth mesEvaluacion){
        if (donaciones.isEmpty()) {
            return 0;
        }

        List<YearMonth> periodos = donaciones.stream()
                .map(DonacionRegistrada::GetPeriodo)
                .distinct()
                .sorted()
                .toList();

        int ultimoIndice = periodos.size() - 1;
        if (!periodos.get(ultimoIndice).equals(mesEvaluacion)) {
            return 0;
        }

        int racha = 1;
        for (int i = ultimoIndice; i > 0; i--) {
            if (periodos.get(i - 1).plusMonths(1).equals(periodos.get(i))) {
                racha++;
            } else {
                break;
            }
        }
        return racha;
    }

    public Integer GetCantidadBienesDonados(){
        return CalcularImpactoAcumulado();
    }

    public Integer CalcularImpactoAcumulado(){ //cant bienes donados
        AsegurarContadores();
        return impactoAcumulado;
    }

    public Integer CalcularMayorCantidadUnidadesEnUnaDonacion() {
        return donaciones.stream()
                .mapToInt(DonacionRegistrada::GetCantidadUnidades)
                .max()
                .orElse(0);
    }

    public Integer CalcularTotalDonadoEntre(LocalDate fechaInicio, LocalDate fechaFin) {
        Integer total = 0;

        for (DonacionRegistrada d : donaciones) {
            LocalDate fecha = d.GetFechaIngreso();

            if (!fecha.isBefore(fechaInicio) && !fecha.isAfter(fechaFin)) {
                total += d.GetCantidadBienes();
            }
        }
        return total;
    }

    public Double ObtenerComparacionMensual(YearMonth mesActual, YearMonth mesAnterior) {
        Double totalActual = 0.0;
        Double totalAnterior = 0.0;

        for (DonacionRegistrada d : donaciones) {
            YearMonth periodo = d.GetPeriodo();

            if (periodo.equals(mesActual)) {
                totalActual += d.GetCantidadBienes();
            }

            if (periodo.equals(mesAnterior)) {
                totalAnterior += d.GetCantidadBienes();
            }
        }

        if (totalAnterior == 0) {
            return 0.0;
        }
        return ((totalActual - totalAnterior) / totalAnterior) * 100;
    }

    public List<Integer> ObtenerEvolucionDonacionesPorPeriodo(YearMonth mesInicio, YearMonth mesFinal) {
        List<Integer> cantidadBienesPorMes = new ArrayList<>();

        YearMonth mesActual = mesInicio;

        while (!mesActual.isAfter(mesFinal)) {
            int totalMes = 0;

            for (DonacionRegistrada d : donaciones) {
                if (d.GetPeriodo().equals(mesActual)) {
                    totalMes += d.GetCantidadBienes();
                }
            }

            cantidadBienesPorMes.add(totalMes);
            mesActual = mesActual.plusMonths(1);
        }
        return cantidadBienesPorMes;
    }

    public void GanarInsignia(Insignia nuevaInsignia) {
        if (!this.insigniasGanadas.contains(nuevaInsignia)) {
            this.insigniasGanadas.add(nuevaInsignia);
        }
    }

    private Boolean YaTieneInsignia(Insignia insignia) {
        return this.insigniasGanadas.contains(insignia);
    }

    public CategoriaDonante GetCategoriaActual() {
        if(categoriaActual == null){
            switch(nombreCategoriaActual == null ? "" : nombreCategoriaActual){
                case "Sostenedor":
                    categoriaActual = new Sostenedor();
                    break;
                case "Transformador":
                    categoriaActual = new Transformador();
                    break;
                case "Colaborador":
                default:
                    categoriaActual = new Colaborador();
                    break;
            }
            this.nombreCategoriaActual = categoriaActual.GetNombre();
        }
        return categoriaActual;
    }

    public Integer CalcularMisionesCumplidasEn(YearMonth mes){
        LocalDate finDeMes = mes.atEndOfMonth();
        LocalDate finDeMesAnterior = mes.minusMonths(1).atEndOfMonth();
 
        return ContarMisionesNuevasEntre(finDeMesAnterior, finDeMes);
    }

    private Integer ContarMisionesNuevasEntre(LocalDate fechaInicio, LocalDate fechaFin) {
        DonanteIncentivos snapshotInicio = CrearSnapshotHasta(fechaInicio);
        DonanteIncentivos snapshotFin = CrearSnapshotHasta(fechaFin);
 
        int nuevas = 0;
        for (CategoriaDonante categoria = new Colaborador(); categoria != null;
                categoria = categoria.GetSiguienteCategoria()) {
            for (Mision mision : categoria.GetMisionesDelNivel()) {
                boolean estabaCumplidaAntes = estaCumplidaEn(mision, snapshotInicio, YearMonth.from(fechaInicio));
                boolean estaCumplidaAhora = estaCumplidaEn(mision, snapshotFin, YearMonth.from(fechaFin));
                if (!estabaCumplidaAntes && estaCumplidaAhora) {
                    nuevas++;
                }
            }
        }
 
        return nuevas;
    }

    private boolean estaCumplidaEn(Mision mision, DonanteIncentivos snapshot, YearMonth mesEvaluacion) {
        if (mision instanceof MisionRacha misionRacha) {
            return misionRacha.EstaCumplidaPor(snapshot, mesEvaluacion);
        }
        return mision.EstaCumplidaPor(snapshot);
    }

    private DonanteIncentivos CrearSnapshotHasta(LocalDate fechaLimite) {
        List<DonacionRegistrada> filtradas = new ArrayList<>();
        for (DonacionRegistrada d : this.donaciones) {
            if (!d.GetFechaIngreso().isAfter(fechaLimite)) {
                filtradas.add(d);
            }
        }
 
        DonanteIncentivos snapshot = new DonanteIncentivos(this.identificador, this.nombreUsuario);
        snapshot.donaciones = filtradas;
        snapshot.RecalcularContadores();
        return snapshot;
    }

    public YearMonth GetMesPrimeraDonacion(){
        if (donaciones.isEmpty()) {
            return YearMonth.now();
        }
 
        LocalDate fechaMasAntigua = donaciones.get(0).GetFechaIngreso();
        for (DonacionRegistrada d : donaciones) {
            if (d.GetFechaIngreso().isBefore(fechaMasAntigua)) {
                fechaMasAntigua = d.GetFechaIngreso();
            }
        }
        return YearMonth.from(fechaMasAntigua);
    }


    public String GetNombreCategoriaActual() { return nombreCategoriaActual; }

    public String GetIdentificador() { return identificador; }

    public String GetNombreUsuario() {
        return nombreUsuario == null ? identificador : nombreUsuario;
    }

    public void SetNombreUsuario(String nombreUsuario) { this.nombreUsuario = nombreUsuario; }

    public List<DonacionRegistrada> GetDonaciones() { return donaciones; }

    public List<Insignia> GetInsigniasGanadas() { return insigniasGanadas; }
}