package org.donatrack.service;

import java.util.List;

import org.donatrack.controller.dto.Categorias.ActualizarCategoriaDTO;
import org.donatrack.controller.dto.Categorias.ActualizarSubcategoriaDTO;
import org.donatrack.controller.dto.Categorias.CrearCategoriaDTO;
import org.donatrack.controller.dto.Categorias.CrearSubcategoriaDTO;
import org.donatrack.controller.dto.Categorias.FiltrosSubcategoriaDTO;
import org.donatrack.dominio.categoria.Categoria;
import org.donatrack.dominio.categoria.Subcategoria;
import org.donatrack.repository.CategoriasRepository;
import org.donatrack.repository.SubcategoriaRepository;
import org.donatrack.service.excepciones.CategoriaEnUsoException;
import org.donatrack.service.excepciones.CategoriaNoEncontradaException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class CategoriasService {

    private static final int LARGO_MAXIMO_NOMBRE = 100;

    private final CategoriasRepository categoriasRepository;
    private final SubcategoriaRepository subcategoriaRepository;

    public CategoriasService(CategoriasRepository categoriasRepository, SubcategoriaRepository subcategoriaRepository) {
        this.categoriasRepository = categoriasRepository;
        this.subcategoriaRepository = subcategoriaRepository;
    }

    // ----- Subcategorias -----
    public List<Subcategoria> obtenerSubcategorias(FiltrosSubcategoriaDTO filtros) {
        return subcategoriaRepository.buscarSubcategorias(filtros.getCategoriaId(), filtros.getNombre());
    }

    public Subcategoria obtenerSubcategoriaPorId(Long id) {
        return subcategoriaRepository.findById(id).orElse(null);
    }

    public Subcategoria registrarSubcategoria(CrearSubcategoriaDTO nuevaSubcategoria) {
        String nombre = validarNombre(nuevaSubcategoria.getNombre(), "la subcategoría");
        if (nuevaSubcategoria.getCategoriaId() == null) {
            throw new IllegalArgumentException("Elegí la categoría a la que pertenece la subcategoría.");
        }
        Categoria categoria = buscarCategoria(nuevaSubcategoria.getCategoriaId());
        if (subcategoriaRepository.existsByNombreIgnoreCaseAndCategoriaId(nombre, categoria.getId())) {
            throw new IllegalArgumentException(
                    "Ya existe la subcategoría \"" + nombre + "\" en la categoría " + categoria.getNombre() + ".");
        }
        Subcategoria subcategoria = new Subcategoria(nombre, categoria);
        subcategoria.setPerecedero(Boolean.TRUE.equals(nuevaSubcategoria.getPerecedero()));
        subcategoria.setRequiereEstadoUso(Boolean.TRUE.equals(nuevaSubcategoria.getRequiereEstadoUso()));
        subcategoriaRepository.save(subcategoria);
        categoria.agregarSubcategoria(subcategoria);
        return subcategoria;
    }

    public Subcategoria actualizarSubcategoria(Long id, ActualizarSubcategoriaDTO datosActualizacion) {
        Subcategoria subcategoria = subcategoriaRepository.findById(id)
                .orElseThrow(() -> new CategoriaNoEncontradaException("No se encontró la subcategoría #" + id + "."));
        if (datosActualizacion.getCategoriaId() != null) {
            subcategoria.setCategoria(buscarCategoria(datosActualizacion.getCategoriaId()));
        }
        if (datosActualizacion.getNombre() != null) {
            subcategoria.setNombre(validarNombre(datosActualizacion.getNombre(), "la subcategoría"));
        }
        Long categoriaId = subcategoria.getCategoria() != null ? subcategoria.getCategoria().getId() : null;
        if (categoriaId != null && subcategoriaRepository
                .existsByNombreIgnoreCaseAndCategoriaIdAndIdNot(subcategoria.getNombre(), categoriaId, id)) {
            throw new IllegalArgumentException("Ya existe la subcategoría \"" + subcategoria.getNombre()
                    + "\" en la categoría " + subcategoria.getCategoria().getNombre() + ".");
        }
        if (datosActualizacion.getPerecedero() != null) {
            subcategoria.setPerecedero(datosActualizacion.getPerecedero());
        }
        if (datosActualizacion.getRequiereEstadoUso() != null) {
            subcategoria.setRequiereEstadoUso(datosActualizacion.getRequiereEstadoUso());
        }
        subcategoriaRepository.save(subcategoria);
        return subcategoria;
    }

    public void eliminarSubCategoriaPorId(Long id) {
        if (!subcategoriaRepository.existsById(id)) {
            throw new CategoriaNoEncontradaException("No se encontró la subcategoría #" + id + ".");
        }
        try {
            subcategoriaRepository.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw new CategoriaEnUsoException(
                    "No se puede eliminar la subcategoría: hay bienes o necesidades que la usan.");
        }
    }

    // ----- Categorias -----
    public List<Categoria> obtenerCategorias() {
        return categoriasRepository.findAllCategorias();
    }

    public Categoria obtenerCategoriaId(Long id) {
        return categoriasRepository.findById(id).orElse(null);
    }

    public Categoria registrarCategoria(CrearCategoriaDTO nuevaCategoria) {
        String nombre = validarNombre(nuevaCategoria.getNombre(), "la categoría");
        if (categoriasRepository.existsByNombreIgnoreCase(nombre)) {
            throw new IllegalArgumentException("Ya existe la categoría \"" + nombre + "\".");
        }
        Categoria categoria = new Categoria(nombre);
        categoriasRepository.saveCategoria(categoria);
        return categoria;
    }

    public Categoria actualizarCategoria(Long id, ActualizarCategoriaDTO datosActualizacion) {
        Categoria categoria = buscarCategoria(id);
        if (datosActualizacion.getNombre() != null) {
            String nombre = validarNombre(datosActualizacion.getNombre(), "la categoría");
            if (categoriasRepository.existsByNombreIgnoreCaseAndIdNot(nombre, id)) {
                throw new IllegalArgumentException("Ya existe la categoría \"" + nombre + "\".");
            }
            categoria.setNombre(nombre);
        }
        categoriasRepository.saveCategoria(categoria);
        return categoria;
    }

    // Una categoría con subcategorías no se borra: el cascade de JPA se llevaría puestas las
    // subcategorías (y fallaría si algún bien las usa). Primero hay que mover o borrar sus subcategorías.
    public void eliminarCategoriaPorId(Long id) {
        buscarCategoria(id);
        if (subcategoriaRepository.existsByCategoriaId(id)) {
            throw new CategoriaEnUsoException(
                    "No se puede eliminar la categoría: primero eliminá o mové sus subcategorías.");
        }
        try {
            categoriasRepository.deleteCategoria(id);
        } catch (DataIntegrityViolationException e) {
            throw new CategoriaEnUsoException("No se puede eliminar la categoría: todavía está en uso.");
        }
    }

    private Categoria buscarCategoria(Long id) {
        return categoriasRepository.findById(id)
                .orElseThrow(() -> new CategoriaNoEncontradaException("No se encontró la categoría #" + id + "."));
    }

    private static String validarNombre(String nombre, String recurso) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.isEmpty()) {
            throw new IllegalArgumentException("Completá el nombre de " + recurso + ".");
        }
        if (limpio.length() > LARGO_MAXIMO_NOMBRE) {
            throw new IllegalArgumentException(
                    "El nombre de " + recurso + " admite hasta " + LARGO_MAXIMO_NOMBRE + " caracteres.");
        }
        return limpio;
    }
}
