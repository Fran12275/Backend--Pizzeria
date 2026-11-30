package org.pizzeria.controller;

import org.pizzeria.controller.dao.PedidoDao;
import org.pizzeria.controller.dao.impl.JdbcPedidoDao;
import org.pizzeria.exception.ClienteNoEncontradoException;
import org.pizzeria.exception.LineaPedidoNoEncontradaException;
import org.pizzeria.exception.PedidoNoEncontradoException;
import org.pizzeria.exception.ProductoNoEncontradoException;
import org.pizzeria.model.Cliente;
import org.pizzeria.model.pedido.EstadoPedido;
import org.pizzeria.model.pedido.LineaPedido;
import org.pizzeria.model.Pagable;
import org.pizzeria.model.pedido.Pedido;
import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;
import org.pizzeria.utils.PedidoGsonUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.Optional;

// Cada operacion lee el pedido de MySQL, lo cambia con sus reglas (Pedido) y guarda el cambio con el DAO
public class PedidoController {
    private final PedidoDao pedidoDao = JdbcPedidoDao.getInstance();

    private final ClienteController clienteController;
    private final ProductoController productoController;

    public PedidoController(ClienteController clienteController, ProductoController productoController){
        this.clienteController = clienteController;
        this.productoController = productoController;
    }

    // Anadir al carrito: producto, cantidad y tamano. La linea guarda el tamano y su precio (en la pasta, null)
    public LineaPedido addLineaPedido(long clienteId, long productoId, int cantidad, Size size)
            throws ProductoNoEncontradoException, ClienteNoEncontradoException, SQLException {
        if (cantidad <= 0) { throw new IllegalArgumentException("La cantidad debe ser mayor que 0");}
        Cliente cliente = clienteController.buscarPorId(clienteId);
        Producto producto = productoController.buscarPorId(productoId);
        // Primero la linea: si el tamano no vale, falla aqui y no se toca ningun pedido
        LineaPedido linea = new LineaPedido(0, cantidad, producto, size);

        Optional<Pedido> pendiente = buscarPedidoPendiente(cliente);
        if (pendiente.isPresent()) {
            pendiente.get().agregarLinea(linea);
            pedidoDao.addLinea(pendiente.get(), linea);
        } else {
            guardarPedidoNuevo(cliente, linea);
        }
        return linea;
    }

    // El filtro lo hace MySQL: solo se lee el pedido pendiente, no todos los del cliente
    private Optional<Pedido> buscarPedidoPendiente(Cliente cliente) throws SQLException {
        return pedidoDao.findPendienteByCliente(cliente.getId());
    }

    // Finalizar y cancelar necesitan el unico pedido pendiente que deberia tener el cliente: si no lo hay, no hay nada que hacer
    private Pedido obtenerPedidoPendiente(Cliente cliente) throws PedidoNoEncontradoException, SQLException {
        if (cliente == null) {
            throw new IllegalArgumentException("El cliente no puede ser null");
        }
        return buscarPedidoPendiente(cliente)
                .orElseThrow(() -> new PedidoNoEncontradoException(
                        "El cliente " + cliente.getEmail() + " no tiene ningún pedido pendiente"));
    }

    // Un pedido nuevo se guarda con su primera linea, en la misma transaccion: nunca queda un pedido vacio
    private void guardarPedidoNuevo(Cliente cliente, LineaPedido linea) throws SQLException {
        Pedido pedido = new Pedido(0, new Date(), cliente);
        pedido.agregarLinea(linea);
        pedidoDao.save(pedido);
    }

    public Pedido buscarPorId(long id) throws PedidoNoEncontradoException, SQLException {
        return pedidoDao.findById(id)
                .orElseThrow(() -> new PedidoNoEncontradoException("No existe ningún pedido con id " + id));
    }

    public List<Pedido> listarPorCliente(long clienteId) throws ClienteNoEncontradoException, SQLException{
        clienteController.buscarPorId(clienteId);
        return pedidoDao.findByCliente(clienteId);
    }

    public List<Pedido> listarPorEstado(EstadoPedido estado) throws SQLException {
        return pedidoDao.findByEstado(estado);
    }

    public List<LineaPedido> listarLineas(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        buscarPorId(pedidoId);
        return pedidoDao.findLineasByPedido(pedidoId);
    }

    public List<Pedido> listarTodos() throws SQLException { return pedidoDao.findAll();}

    // Quitar del carrito: solo en un pedido pendiente, y su subtotal se resta del total
    public void quitarLineaPedido(long pedidoId, long lineaId)
            throws PedidoNoEncontradoException, LineaPedidoNoEncontradaException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        LineaPedido linea = pedido.buscarLinea(lineaId)
                .orElseThrow(() -> new LineaPedidoNoEncontradaException(
                        "El pedido " + pedidoId + " no tiene ninguna línea con id " + lineaId));
        pedido.quitarLinea(linea);
        pedidoDao.removeLinea(pedido, linea);
    }

    // Finalizar: se busca el pedido pendiente del cliente, se cobra y pasa a FINALIZADO con su metodo de pago
    public void finalizarPedido(Cliente cliente, Pagable metodoPago) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = obtenerPedidoPendiente(cliente);
        pedido.pagar(metodoPago);
        pedidoDao.update(pedido);
    }

    // Cancelar: se busca el pedido pendiente del cliente y pasa a CANCELADO
    public void cancelarPedido(Cliente cliente) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = obtenerPedidoPendiente(cliente);
        pedido.cancelar();
        pedidoDao.update(pedido);
    }

    public void entregarPedido(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        pedido.entregar();
        pedidoDao.update(pedido);
    }

    // Solo pendientes o cancelados; sus lineas se borran con el (ON DELETE CASCADE)
    public void eliminarPedido(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        pedido.comprobarQueSePuedeBorrar();
        pedidoDao.delete(pedidoId);
    }

    public List<Pedido> importarPedidos() throws IOException {
        return PedidoGsonUtils.importarPedidos();
    }

    public List<Pedido> importarPedidos(Path ruta) throws IOException {
        return PedidoGsonUtils.importarPedidos(ruta);
    }

    // Exporta todos los pedidos guardados
    public void exportarPedidos() throws IOException, SQLException {
        PedidoGsonUtils.exportarPedidos(listarTodos());
    }

    public void exportarPedidos(Path ruta) throws IOException, SQLException {
        PedidoGsonUtils.exportarPedidos(listarTodos(), ruta);
    }
}
