package org.pizzeria.controller.dao;

import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Producto;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * DAO de productos: el CRUD de {@link Dao} más las consultas propias del catálogo.
 */
public interface ProductoDao extends Dao<Producto> {

    /**
     * Busca un producto por nombre (sin distinguir mayúsculas).
     *
     * @param nombre nombre a buscar
     * @return el producto, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<Producto> findByNombre(String nombre) throws SQLException;

    /**
     * Los ingredientes de un producto, leídos en una sola consulta (JOIN con ingrediente).
     *
     * @param productoId id del producto
     * @return sus ingredientes (vacía para las bebidas)
     * @throws SQLException si falla el acceso a la base de datos
     */
    List<Ingrediente> findIngredientesByProducto(long productoId) throws SQLException;

    /**
     * @param id id del producto
     * @return {@code true} si el producto está en alguna línea de pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    boolean estaEnUso(long id) throws SQLException;
}
