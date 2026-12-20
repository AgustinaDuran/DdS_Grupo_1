package org.donatrack.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.donatrack.dominio.bien.BienEstado;
import org.donatrack.dominio.bien.ItemBien;
import org.donatrack.dominio.categoria.Categoria;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.dominio.contacto.Contacto;
import org.donatrack.dominio.donacion.Donacion;
import org.donatrack.dominio.donacion.TipoEstado;
import org.donatrack.dominio.donante.DonantePersona;
import org.donatrack.dominio.entidadBeneficiaria.EntidadBeneficiaria;
import org.donatrack.dominio.entidadBeneficiaria.TipoEntidadBeneficiaria;
import org.donatrack.dominio.necesidades.NecesidadRecurrente;
import org.donatrack.dominio.necesidades.Periodo;
import org.donatrack.dominio.necesidades.TipoPeriodo;
import org.donatrack.dominio.usuario.persona.Persona;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import jakarta.persistence.EntityManager;

@DataJpaTest
class PersistenciaJpaTest {
    @Autowired
    private EntityManager entityManager;

    @Autowired
    private NecesidadesRepository necesidadesRepository;

    @Test
    void persisteUnaDonacionConSusRelaciones() {
        Categoria categoria = new Categoria("Alimentos");
        Subcategoria subcategoria = new Subcategoria("No perecederos", categoria);
        Persona persona = new Persona("Ana", "Perez", 30, "12345678", "F", "Calle 1",
                new Contacto("MAIL", "ana@ejemplo.com"));
        persona.agregarContacto(persona.getContactoPredeterminado());
        DonantePersona donante = new DonantePersona(persona);
        BienEstado bien = new BienEstado("Lata", "Conserva", subcategoria, true);

        entityManager.persist(categoria);
        entityManager.persist(subcategoria);
        entityManager.persist(persona);
        entityManager.persist(donante);
        entityManager.persist(bien);

        Donacion donacion = new Donacion(donante, new ItemBien(bien, 2), subcategoria);
        entityManager.persist(donacion);
        entityManager.flush();
        entityManager.clear();

        Donacion guardada = entityManager.find(Donacion.class, donacion.getId());

        assertThat(guardada.getDonante().getId()).isEqualTo(donante.getId());
        assertThat(guardada.getItemBienes()).hasSize(1);
        assertThat(guardada.getEstadoDonacion().getEstado().name()).isEqualTo("EN_DEPOSITO");
        // @PrePersist: toda donación nueva sale con su código de seguimiento.
        assertThat(guardada.getCodigoSeguimiento()).hasSize(10);
    }

    @Autowired
    private DonacionesRepository donacionesRepository;

    @Test
    void cuentaDonacionesIngresadasYEntidadesBeneficiadasDesdeUnaFecha() {
        Categoria categoria = new Categoria("Mobiliario");
        Subcategoria subcategoria = new Subcategoria("Sillas", categoria);
        BienEstado bien = new BienEstado("Silla", "De madera", subcategoria, true);
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(TipoEntidadBeneficiaria.COMEDOR, "Calle 3", null);
        entityManager.persist(categoria);
        entityManager.persist(subcategoria);
        entityManager.persist(bien);
        entityManager.persist(entidad);

        // Dos donaciones de la misma entidad entregadas y una en depósito.
        for (int i = 0; i < 2; i++) {
            Donacion entregada = new Donacion(null, new ItemBien(bien, 1), subcategoria);
            entregada.siguiente(entidad); // asignada
            entregada.siguiente();        // lista para entregar
            entregada.siguiente();        // en traslado
            entregada.siguiente();        // entregada
            entityManager.persist(entregada);
        }
        entityManager.persist(new Donacion(null, new ItemBien(bien, 3), subcategoria));
        entityManager.flush();

        LocalDateTime haceUnMes = LocalDateTime.now().minusDays(30);
        assertThat(donacionesRepository.countByFechaIngresoGreaterThanEqual(haceUnMes)).isEqualTo(3);
        assertThat(donacionesRepository.contarEntidadesConEstadoDesde(TipoEstado.ENTREGADA, haceUnMes)).isEqualTo(1);
        // Nada ingresó ni se entregó "mañana".
        LocalDateTime manana = LocalDateTime.now().plusDays(1);
        assertThat(donacionesRepository.countByFechaIngresoGreaterThanEqual(manana)).isZero();
        assertThat(donacionesRepository.contarEntidadesConEstadoDesde(TipoEstado.ENTREGADA, manana)).isZero();
    }

    @Test
    void persisteElProgresoYLaFechaDeReactivacionDeUnaNecesidadRecurrente() {
        Categoria categoria = new Categoria("Alimentos");
        Subcategoria subcategoria = new Subcategoria("Agua", categoria);
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(
                TipoEntidadBeneficiaria.COMEDOR, "Calle 2", null);
        entityManager.persist(categoria);
        entityManager.persist(subcategoria);
        entityManager.persist(entidad);

        NecesidadRecurrente necesidad = new NecesidadRecurrente(
                entidad, subcategoria, "Agua mensual", 2, true, new Periodo(TipoPeriodo.MES, 1));
        entityManager.persist(necesidad);
        necesidad.registrarEntrega(2, LocalDate.of(2026, 3, 31));
        entityManager.flush();
        entityManager.clear();

        NecesidadRecurrente guardada = (NecesidadRecurrente) necesidadesRepository.findById(necesidad.getId())
                .orElseThrow();
        assertThat(guardada.isActiva()).isFalse();
        assertThat(guardada.getCantidadSatisfecha()).isEqualTo(2);
        assertThat(necesidadesRepository.buscarRecurrentesParaReactivar(LocalDate.of(2026, 4, 29))).isEmpty();
        assertThat(necesidadesRepository.buscarRecurrentesParaReactivar(LocalDate.of(2026, 4, 30)))
                .containsExactly(guardada);
    }
}
