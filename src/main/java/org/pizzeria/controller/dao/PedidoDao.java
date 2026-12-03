package org.pizzeria.controller.dao;

import org.pizzeria.model.pedido.EstadoPedido;
import org.pizzeria.model.pedido.LineaPedido;
import org.pizzeria.model.pedido.Pedido;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * DAO de pedidos: el CRUD de {@link Dao} más las búsquedas y la gestión de líneas.
 */
public interface PedidoDao extends Dao<Pedido> {

    /**
     * @param clienteId id del cliente
     * @return todos los pedidos de ese cliente
     * @throws SQLException si falla el acceso a la base de datos
     */
    List<Pedido> findByCliente(long clienteId) throws SQLException;

    /**
     * Busca el único pedido {@code PENDIENTE} del cliente.
     *
     * @param clienteId id del cliente
     * @return el pedido pendiente, o vacío si no tiene ninguno
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<Pedido> findPendienteByCliente(long clienteId) throws SQLException;

    /**
     * @param estado estado a buscar
     * @return los pedidos que están en ese estado
     * @throws SQLException si falla el acceso a la base de datos
     */
    List<Pedido> findByEstado(EstadoPedido estado) throws SQLException;

    /**
     * @param pedidoId id del pedido
     * @return sus líneas, en el orden en que se añadieron
     * @throws SQLException si falla el acceso a la base de datos
     */
    List<LineaPedido> findLineasByPedido(long pedidoId) throws SQLException;

    /**
     * Guarda una línea y también su pedido si todavía no está guardado, en una transacción.
     * El pedido es el de {@code linea.getPedido()}: la línea tiene que estar ya añadida a él.
     *
     * @param linea línea añadida a un pedido con {@code Pedido.agregarLinea}
     * @throws IllegalArgumentException si la línea es {@code null} o no está en ningún pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    void addLinea(LineaPedido linea) throws SQLException;

    /**
     * Borra la línea del pedido y guarda su total nuevo, en una transacción.
     *
     * @param pedido pedido del que se quitó la línea (con el total ya recalculado)
     * @param linea  línea a borrar
     * @throws SQLException si falla el acceso a la base de datos
     */
    void removeLinea(Pedido pedido, LineaPedido linea) throws SQLException;
}
