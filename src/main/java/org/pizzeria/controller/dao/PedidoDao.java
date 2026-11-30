package org.pizzeria.controller.dao;

import org.pizzeria.model.pedido.EstadoPedido;
import org.pizzeria.model.pedido.LineaPedido;
import org.pizzeria.model.pedido.Pedido;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface PedidoDao extends Dao<Pedido> {

    List<Pedido> findByCliente(long clienteId) throws SQLException;

    // El unico pedido PENDIENTE del cliente: Optional vacio si no tiene ninguno
    Optional<Pedido> findPendienteByCliente(long clienteId) throws SQLException;

    List<Pedido> findByEstado(EstadoPedido estado) throws SQLException;

    List<LineaPedido> findLineasByPedido(long pedidoId) throws SQLException;

    // Guarda la linea nueva de un pedido que ya esta guardado y su total nuevo, en una transaccion
    void addLinea(Pedido pedido, LineaPedido linea) throws SQLException;

    // Borra la linea del pedido y guarda su total nuevo, en una transaccion
    void removeLinea(Pedido pedido, LineaPedido linea) throws SQLException;
}
