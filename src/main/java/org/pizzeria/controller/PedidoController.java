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

/**
 * Casos de uso de los pedidos: el carrito (añadir y quitar líneas), pagar, cancelar,
 * entregar, borrar, buscar e importar/exportar en JSON.
 * <p>
 * Flujo de cada operación: lee el pedido de MySQL, lo cambia con sus reglas
 * ({@link Pedido}) y guarda el cambio con el DAO ({@link PedidoDao}).
 * Usa {@link ClienteController} y {@link ProductoController} para comprobar que existen
 * el cliente y el producto.
 */
public class PedidoController {
    private final PedidoDao pedidoDao = JdbcPedidoDao.getInstance();

    private final ClienteController clienteController;
    private final ProductoController productoController;

    /**
     * Crea el controlador de pedidos.
     *
     * @param clienteController para buscar los clientes de los pedidos
     * @param productoController para buscar los productos de las líneas
     */
    public PedidoController(ClienteController clienteController, ProductoController productoController){
        this.clienteController = clienteController;
        this.productoController = productoController;
    }

    /**
     * Añade un producto al carrito del cliente. La línea guarda el tamaño y su precio (en la pasta, tamaño {@code null}).
     * <ol>
     * <li>Busca el cliente y el producto.</li>
     * <li>Crea la línea: si el tamaño no vale, falla aquí y no se toca ningún pedido.</li>
     * <li>Busca el pedido pendiente del cliente o, si no tiene, crea uno nuevo.</li>
     * <li>Añade la línea al pedido y la guarda. Si el pedido era nuevo, el DAO lo guarda junto con
     *     la línea: nunca queda un pedido vacío.</li>
     * </ol>
     *
     * @param clienteId  id del cliente
     * @param productoId id del producto
     * @param cantidad   unidades; tiene que ser mayor que 0
     * @param size       tamaño elegido ({@code null} para la pasta)
     * @return la línea guardada, con su id
     * @throws IllegalArgumentException      si la cantidad o el tamaño no son válidos
     * @throws ProductoNoEncontradoException si el producto no existe
     * @throws ClienteNoEncontradoException  si el cliente no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public LineaPedido addLineaPedido(long clienteId, long productoId, int cantidad, Size size)
            throws ProductoNoEncontradoException, ClienteNoEncontradoException, SQLException {
        if (cantidad <= 0) { throw new IllegalArgumentException("La cantidad debe ser mayor que 0");}
        Cliente cliente = clienteController.buscarPorId(clienteId);
        Producto producto = productoController.buscarPorId(productoId);
        // Primero la linea: si el tamano no vale, falla aqui y no se toca ningun pedido
        LineaPedido linea = new LineaPedido(0, cantidad, producto, size);

        // Sin pedido pendiente se crea uno nuevo: el DAO lo guarda junto con la linea, nunca queda un pedido vacio
        Pedido pedido = buscarPedidoPendiente(cliente)
                .orElseGet(() -> new Pedido(0, new Date(), cliente));
        pedido.agregarLinea(linea);
        pedidoDao.addLinea(linea);
        return linea;
    }

    /**
     * Busca el pedido pendiente del cliente. El filtro lo hace MySQL: solo se lee ese pedido, no todos los del cliente.
     *
     * @param cliente cliente del pedido
     * @return su pedido pendiente, o vacío si no tiene
     * @throws SQLException si falla el acceso a la base de datos
     */
    private Optional<Pedido> buscarPedidoPendiente(Cliente cliente) throws SQLException {
        return pedidoDao.findPendienteByCliente(cliente.getId());
    }

    /**
     * Obtiene el único pedido pendiente que debería tener el cliente (lo usan finalizar y cancelar).
     *
     * @param cliente cliente del pedido
     * @return su pedido pendiente
     * @throws IllegalArgumentException    si el cliente es {@code null}
     * @throws PedidoNoEncontradoException si no tiene ningún pedido pendiente
     * @throws SQLException si falla el acceso a la base de datos
     */
    private Pedido obtenerPedidoPendiente(Cliente cliente) throws PedidoNoEncontradoException, SQLException {
        if (cliente == null) {
            throw new IllegalArgumentException("El cliente no puede ser null");
        }
        return buscarPedidoPendiente(cliente)
                .orElseThrow(() -> new PedidoNoEncontradoException(
                        "El cliente " + cliente.getEmail() + " no tiene ningún pedido pendiente"));
    }

    /**
     * Busca un pedido por su id, con su cliente y sus líneas.
     *
     * @param id id del pedido
     * @return el pedido encontrado
     * @throws PedidoNoEncontradoException si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Pedido buscarPorId(long id) throws PedidoNoEncontradoException, SQLException {
        return pedidoDao.findById(id)
                .orElseThrow(() -> new PedidoNoEncontradoException("No existe ningún pedido con id " + id));
    }

    /**
     * Lista todos los pedidos de un cliente.
     *
     * @param clienteId id del cliente
     * @return sus pedidos, ordenados por id
     * @throws ClienteNoEncontradoException si el cliente no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Pedido> listarPorCliente(long clienteId) throws ClienteNoEncontradoException, SQLException{
        clienteController.buscarPorId(clienteId);
        return pedidoDao.findByCliente(clienteId);
    }

    /**
     * Lista los pedidos que están en un estado.
     *
     * @param estado estado a buscar
     * @return los pedidos en ese estado, ordenados por id
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Pedido> listarPorEstado(EstadoPedido estado) throws SQLException {
        return pedidoDao.findByEstado(estado);
    }

    /**
     * Lista las líneas de un pedido.
     *
     * @param pedidoId id del pedido
     * @return sus líneas, en el orden en que se añadieron
     * @throws PedidoNoEncontradoException si el pedido no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<LineaPedido> listarLineas(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        buscarPorId(pedidoId);
        return pedidoDao.findLineasByPedido(pedidoId);
    }

    /**
     * @return todos los pedidos, ordenados por id
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Pedido> listarTodos() throws SQLException { return pedidoDao.findAll();}

    /**
     * Quita una línea del carrito: solo en un pedido pendiente, y su subtotal se resta del total.
     *
     * @param pedidoId id del pedido
     * @param lineaId  id de la línea a quitar
     * @throws PedidoNoEncontradoException      si el pedido no existe
     * @throws LineaPedidoNoEncontradaException si el pedido no tiene esa línea
     * @throws IllegalStateException            si el pedido ya no está pendiente
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void quitarLineaPedido(long pedidoId, long lineaId)
            throws PedidoNoEncontradoException, LineaPedidoNoEncontradaException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        LineaPedido linea = pedido.buscarLinea(lineaId)
                .orElseThrow(() -> new LineaPedidoNoEncontradaException(
                        "El pedido " + pedidoId + " no tiene ninguna línea con id " + lineaId));
        pedido.quitarLinea(linea);
        pedidoDao.removeLinea(pedido, linea);
    }

    /**
     * Finaliza el pedido: busca el pedido pendiente del cliente, lo cobra y lo pasa a
     * {@code FINALIZADO} guardando su método de pago.
     *
     * @param cliente    cliente que paga
     * @param metodoPago tarjeta o efectivo
     * @throws PedidoNoEncontradoException si el cliente no tiene pedido pendiente
     * @throws IllegalArgumentException    si el método de pago es {@code null}
     * @throws IllegalStateException       si el pedido no tiene líneas
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void finalizarPedido(Cliente cliente, Pagable metodoPago) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = obtenerPedidoPendiente(cliente);
        pedido.pagar(metodoPago);
        pedidoDao.update(pedido);
    }

    /**
     * Cancela el pedido pendiente del cliente (pasa a {@code CANCELADO}).
     *
     * @param cliente cliente del pedido
     * @throws PedidoNoEncontradoException si el cliente no tiene pedido pendiente
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void cancelarPedido(Cliente cliente) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = obtenerPedidoPendiente(cliente);
        pedido.cancelar();
        pedidoDao.update(pedido);
    }

    /**
     * Marca como {@code ENTREGADO} un pedido ya pagado.
     *
     * @param pedidoId id del pedido
     * @throws PedidoNoEncontradoException si el pedido no existe
     * @throws IllegalStateException       si el pedido no está {@code FINALIZADO}
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void entregarPedido(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        pedido.entregar();
        pedidoDao.update(pedido);
    }

    /**
     * Borra un pedido. Solo pendientes o cancelados; sus líneas se borran con él ({@code ON DELETE CASCADE}).
     *
     * @param pedidoId id del pedido
     * @throws PedidoNoEncontradoException si el pedido no existe
     * @throws IllegalStateException       si el pedido está pagado o entregado
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void eliminarPedido(long pedidoId) throws PedidoNoEncontradoException, SQLException {
        Pedido pedido = buscarPorId(pedidoId);
        pedido.comprobarQueSePuedeBorrar();
        pedidoDao.delete(pedidoId);
    }

    /**
     * Lee los pedidos del fichero por defecto {@code pedidos.json}.
     *
     * @return los pedidos leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es válido
     */
    public List<Pedido> importarPedidos() throws IOException {
        return PedidoGsonUtils.importarPedidos();
    }

    /**
     * Lee los pedidos de un fichero JSON.
     *
     * @param ruta fichero a leer
     * @return los pedidos leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es válido
     */
    public List<Pedido> importarPedidos(Path ruta) throws IOException {
        return PedidoGsonUtils.importarPedidos(ruta);
    }

    /**
     * Exporta todos los pedidos guardados al fichero por defecto {@code pedidos.json}.
     *
     * @throws IOException  si no se puede escribir el fichero
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void exportarPedidos() throws IOException, SQLException {
        PedidoGsonUtils.exportarPedidos(listarTodos());
    }

    /**
     * Exporta todos los pedidos guardados a un fichero JSON.
     *
     * @param ruta fichero de destino
     * @throws IOException  si no se puede escribir el fichero
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void exportarPedidos(Path ruta) throws IOException, SQLException {
        PedidoGsonUtils.exportarPedidos(listarTodos(), ruta);
    }
}
