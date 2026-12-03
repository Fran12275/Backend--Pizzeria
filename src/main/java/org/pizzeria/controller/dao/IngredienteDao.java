package org.pizzeria.controller.dao;

import org.pizzeria.model.product.Ingrediente;

import java.sql.SQLException;
import java.util.Optional;

/**
 * DAO de ingredientes: el CRUD de {@link Dao} más las consultas propias del ingrediente.
 */
public interface IngredienteDao extends Dao<Ingrediente> {

    /**
     * Busca un ingrediente por nombre (sin distinguir mayúsculas).
     *
     * @param nombre nombre a buscar
     * @return el ingrediente, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<Ingrediente> findByNombre(String nombre) throws SQLException;

    /**
     * @param id id del ingrediente
     * @return {@code true} si algún producto lleva este ingrediente
     * @throws SQLException si falla el acceso a la base de datos
     */
    boolean estaEnUso(long id) throws SQLException;
}
