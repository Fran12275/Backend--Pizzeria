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

/**
 * Casos de uso de los ingredientes: alta, búsquedas, actualización y borrado.
 * <p>
 * Flujo: valida los datos y las reglas (nombre único, stock no negativo, no borrar un ingrediente
 * que usa algún producto) y después delega en {@link IngredienteDao}.
 */
public class IngredienteController {
    private final IngredienteDao ingredienteDao = JdbcIngredienteDao.getInstance();

    /**
     * Da de alta un ingrediente. Al guardarlo, MySQL genera el id y se le pone a este mismo objeto.
     *
     * @param ingredienteSinId ingrediente con nombre y stock, sin id
     * @return el mismo ingrediente, ya con su id
     * @throws IllegalArgumentException     si falta el nombre o el stock es negativo
     * @throws IngredienteYaExisteException si ya existe un ingrediente con ese nombre
     * @throws SQLException si falla el acceso a la base de datos
     */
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

    /**
     * Busca un ingrediente por su id.
     *
     * @param id id del ingrediente
     * @return el ingrediente encontrado
     * @throws IngredienteNoEncontradoException si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Ingrediente buscarPorId(long id) throws IngredienteNoEncontradoException, SQLException {
        return ingredienteDao.findById(id)
                .orElseThrow(() -> new IngredienteNoEncontradoException("No existe ningún ingrediente con id " + id));
    }

    /**
     * Busca un ingrediente por su nombre. MySQL no distingue mayúsculas: "tomate" encuentra a "Tomate".
     *
     * @param nombre nombre a buscar
     * @return el ingrediente, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Optional<Ingrediente> buscarPorNombre(String nombre) throws SQLException {
        return ingredienteDao.findByNombre(nombre);
    }

    /**
     * @return todos los ingredientes, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Ingrediente> listarTodos() throws SQLException { return ingredienteDao.findAll();}

    /**
     * Guarda el nombre y el stock nuevos de un ingrediente que ya existe.
     *
     * @param ingrediente ingrediente con su id y los datos nuevos
     * @throws IllegalArgumentException         si falta el nombre o el stock es negativo
     * @throws IngredienteNoEncontradoException si no existe ningún ingrediente con ese id
     * @throws IngredienteYaExisteException     si el nombre nuevo ya lo tiene otro ingrediente
     * @throws SQLException si falla el acceso a la base de datos
     */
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

    /**
     * Borra un ingrediente. No se borra uno que lleva algún producto
     * (en MySQL también lo impide el {@code ON DELETE RESTRICT}).
     *
     * @param id id del ingrediente
     * @throws IngredienteNoEncontradoException si no existe
     * @throws IngredienteEnUsoException        si algún producto lo usa
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void eliminar(long id) throws IngredienteNoEncontradoException, IngredienteEnUsoException, SQLException {
        Ingrediente ingrediente = buscarPorId(id);
        if (ingredienteDao.estaEnUso(id)) {
            throw new IngredienteEnUsoException("El ingrediente " + ingrediente.getNombre()
                    + " lo usa algún producto y no se puede borrar");
        }
        ingredienteDao.delete(id);
    }

    /**
     * Comprueba si el nombre lo tiene otro ingrediente. Su propio nombre no cuenta.
     *
     * @param ingrediente ingrediente que se quiere actualizar
     * @return {@code true} si otro ingrediente ya usa ese nombre
     * @throws SQLException si falla el acceso a la base de datos
     */
    private boolean nombreDeOtroIngrediente(Ingrediente ingrediente) throws SQLException {
        return buscarPorNombre(ingrediente.getNombre())
                .filter(otro -> otro.getId() != ingrediente.getId())
                .isPresent();
    }

    /**
     * Comprueba que el ingrediente no sea {@code null}, tenga nombre y su stock no sea negativo.
     * Se valida aquí y no en el constructor: OpenCSV crea los ingredientes con el constructor vacío y los setters.
     *
     * @param ingrediente ingrediente a comprobar
     * @throws IllegalArgumentException si algún dato no es válido
     */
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
