package org.pizzeria.controller;

import org.pizzeria.controller.dao.IngredienteDao;
import org.pizzeria.controller.dao.impl.JdbcIngredienteDao;
import org.pizzeria.exception.IngredienteEnUsoException;
import org.pizzeria.exception.IngredienteNoEncontradoException;
import org.pizzeria.exception.IngredienteYaExisteException;
import org.pizzeria.model.product.Ingrediente;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class IngredienteController {
    private final IngredienteDao ingredienteDao = JdbcIngredienteDao.getInstance();

    public Ingrediente agregar(Ingrediente ingredienteSinId) throws IngredienteYaExisteException, SQLException {
        validarDatosIngrediente(ingredienteSinId);
        if (buscarPorNombre(ingredienteSinId.getNombre()).isPresent()) {
            throw new IngredienteYaExisteException("Ya existe un ingrediente con el nombre: "
                    + ingredienteSinId.getNombre());
        }
        // Al guardarlo, MySQL genera el id y save se lo pone a este mismo objeto
        ingredienteDao.save(ingredienteSinId);
        return ingredienteSinId;
    }

    public Ingrediente buscarPorId(long id) throws IngredienteNoEncontradoException, SQLException {
        return ingredienteDao.findById(id)
                .orElseThrow(() -> new IngredienteNoEncontradoException("No existe ningún ingrediente con id " + id));
    }

    // MySQL no distingue mayusculas: "tomate" encuentra a "Tomate"
    public Optional<Ingrediente> buscarPorNombre(String nombre) throws SQLException {
        return ingredienteDao.findByNombre(nombre);
    }

    public List<Ingrediente> listarTodos() throws SQLException { return ingredienteDao.findAll();}

    public void actualizar(Ingrediente ingrediente)
            throws IngredienteNoEncontradoException, IngredienteYaExisteException, SQLException {
        validarDatosIngrediente(ingrediente);
        // Solo se actualiza un ingrediente que ya existe: si no, IngredienteNoEncontradoException
        buscarPorId(ingrediente.getId());
        if (nombreDeOtroIngrediente(ingrediente)) {
            throw new IngredienteYaExisteException("Ya existe otro ingrediente con el nombre: "
                    + ingrediente.getNombre());
        }
        ingredienteDao.update(ingrediente);
    }

    // No se borra un ingrediente que lleva algun producto (en MySQL tambien lo impide el ON DELETE RESTRICT)
    public void eliminar(long id) throws IngredienteNoEncontradoException, IngredienteEnUsoException, SQLException {
        Ingrediente ingrediente = buscarPorId(id);
        if (ingredienteDao.estaEnUso(id)) {
            throw new IngredienteEnUsoException("El ingrediente " + ingrediente.getNombre()
                    + " lo usa algún producto y no se puede borrar");
        }
        ingredienteDao.delete(id);
    }

    // Su propio nombre no cuenta: solo choca si lo tiene otro ingrediente
    private boolean nombreDeOtroIngrediente(Ingrediente ingrediente) throws SQLException {
        return buscarPorNombre(ingrediente.getNombre())
                .filter(otro -> otro.getId() != ingrediente.getId())
                .isPresent();
    }

    // Aqui y no en el constructor: OpenCSV crea los ingredientes con el constructor vacio y los setters
    private static void validarDatosIngrediente(Ingrediente ingrediente) {
        if (ingrediente == null) {
            throw new IllegalArgumentException("El ingrediente no puede ser null");
        }
        if (ingrediente.getNombre() == null || ingrediente.getNombre().isBlank()) {
            throw new IllegalArgumentException("El nombre es un dato obligatorio");
        }
        if (ingrediente.getStock() < 0) {
            throw new IllegalArgumentException("El stock no puede ser negativo");
        }
    }
}
