package org.pizzeria.controller.dao;

import org.pizzeria.model.product.Ingrediente;

import java.sql.SQLException;
import java.util.Optional;

public interface IngredienteDao extends Dao<Ingrediente> {

    Optional<Ingrediente> findByNombre(String nombre) throws SQLException;

    // true si algun producto lleva este ingrediente
    boolean estaEnUso(long id) throws SQLException;
}
