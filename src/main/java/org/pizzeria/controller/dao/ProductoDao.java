package org.pizzeria.controller.dao;

import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Producto;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface ProductoDao extends Dao<Producto> {

    Optional<Producto> findByNombre(String nombre) throws SQLException;

    // Los ingredientes de un producto, leidos en una sola consulta (JOIN con ingrediente)
    List<Ingrediente> findIngredientesByProducto(long productoId) throws SQLException;

    // true si el producto esta en alguna linea de pedido
    boolean estaEnUso(long id) throws SQLException;
}
