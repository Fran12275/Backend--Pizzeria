package org.pizzeria.controller.dao.impl;

import org.pizzeria.controller.dao.PedidoDao;
import org.pizzeria.controller.dao.ProductoDao;
import org.pizzeria.model.Cliente;
import org.pizzeria.model.Pagable;
import org.pizzeria.model.PagoConTarjeta;
import org.pizzeria.model.PagoEnEfectivo;
import org.pizzeria.model.pedido.EstadoPedido;
import org.pizzeria.model.pedido.LineaPedido;
import org.pizzeria.model.pedido.Pedido;
import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;
import org.pizzeria.utils.DatabaseConf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.pizzeria.controller.dao.impl.JdbcUtils.asignarParametros;
import static org.pizzeria.controller.dao.impl.JdbcUtils.ejecutar;
import static org.pizzeria.controller.dao.impl.JdbcUtils.insertar;

/**
 * Implementación JDBC de {@link PedidoDao} sobre las tablas {@code pedido} y {@code linea_pedido}.
 * <p>
 * Para leer pedidos se hacen dos consultas (líneas y pedidos con su cliente) más la lectura del
 * catálogo con {@link JdbcProductoDao}, se lea un pedido o se lean todos. Las escrituras de varias
 * sentencias van en transacción.
 * <p>
 * Es un singleton: la única instancia se crea al cargar la clase.
 */
public final class JdbcPedidoDao implements PedidoDao {

    // Singleton: la unica instancia se crea al cargar la clase, asi no hay problemas con varios hilos
    private static final JdbcPedidoDao INSTANCIA = new JdbcPedidoDao();

    // Los datos siempre van como parametros "?" del PreparedStatement, nunca pegados al SQL: asi se evita la inyeccion SQL.
    // El estado no va en el INSERT: MySQL pone PENDIENTE por defecto. El metodo de pago tampoco: queda NULL hasta pagar
    private static final String INSERT_PEDIDO = "INSERT INTO pedido (fecha, precio_total, cliente_id) VALUES (?, ?, ?)";
    private static final String INSERT_LINEA =
            "INSERT INTO linea_pedido (pedido_id, producto_id, cantidad, size, precio_unitario) VALUES (?, ?, ?, ?, ?)";
    private static final String UPDATE = "UPDATE pedido SET estado = ?, precio_total = ?, metodo_pago = ? WHERE id = ?";
    private static final String UPDATE_TOTAL = "UPDATE pedido SET precio_total = ? WHERE id = ?";
    private static final String DELETE_LINEA = "DELETE FROM linea_pedido WHERE id = ? AND pedido_id = ?";
    // Sus lineas se borran con el (ON DELETE CASCADE)
    private static final String DELETE = "DELETE FROM pedido WHERE id = ?";

    // El cliente de cada pedido llega en la misma consulta (JOIN)
    private static final String SELECT_PEDIDOS = """
            SELECT p.id, p.fecha, p.estado, p.precio_total, p.metodo_pago,
                   c.id AS cliente_id, c.dni, c.nombre, c.direccion, c.telefono, c.email, c.password
            FROM pedido p
            JOIN cliente c ON c.id = p.cliente_id""";
    private static final String SELECT_LINEAS =
            "SELECT id, pedido_id, producto_id, cantidad, size, precio_unitario FROM linea_pedido";

    /**
     * Lo que se añade a las dos consultas para leer todos los pedidos, uno por id, los de un cliente,
     * los de un estado o el pendiente de un cliente.
     *
     * @param pedidos WHERE para la consulta de pedidos
     * @param lineas  WHERE para la consulta de líneas
     */
    private record Filtro(String pedidos, String lineas) {
    }

    private static final Filtro TODOS = new Filtro("", "");
    private static final Filtro POR_ID = new Filtro(" WHERE p.id = ?", " WHERE pedido_id = ?");
    private static final Filtro POR_CLIENTE = new Filtro(
            " WHERE p.cliente_id = ?",
            " WHERE pedido_id IN (SELECT id FROM pedido WHERE cliente_id = ?)");
    private static final Filtro POR_ESTADO = new Filtro(
            " WHERE p.estado = ?",
            " WHERE pedido_id IN (SELECT id FROM pedido WHERE estado = ?)");
    // 'PENDIENTE' es fijo, no lo escribe el usuario: puede ir en el SQL sin riesgo de inyeccion
    private static final Filtro PENDIENTE_POR_CLIENTE = new Filtro(
            " WHERE p.cliente_id = ? AND p.estado = 'PENDIENTE'",
            " WHERE pedido_id IN (SELECT id FROM pedido WHERE cliente_id = ? AND estado = 'PENDIENTE')");

    // Los productos de las lineas los lee su propio DAO
    private final ProductoDao productoDao = JdbcProductoDao.getInstance();

    /**
     * Constructor privado: se usa la instancia única de {@link #getInstance()}.
     */
    private JdbcPedidoDao() {
    }

    /**
     * @return la única instancia del DAO (singleton)
     */
    public static JdbcPedidoDao getInstance() {
        return INSTANCIA;
    }

    /**
     * {@inheritDoc}
     * <p>
     * El pedido y sus líneas en una transacción: si una línea falla, tampoco queda el pedido.
     * Los ids se ponen lo último: si el pedido ya tenía id, el rollback lo deshace todo.
     */
    @Override
    public void save(Pedido pedido) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long id = insertarPedido(conn, pedido);
            List<Long> idsLineas = new ArrayList<>();
            for (LineaPedido linea : pedido.getLineas()) {
                idsLineas.add(insertarLinea(conn, id, linea));
            }
            // Lo ultimo: si el pedido ya tenia id, setId lanza IllegalStateException y el rollback lo deshace todo
            pedido.setId(id);
            ponerIds(pedido.getLineas(), idsLineas);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Pedido> findById(long id) throws SQLException {
        return buscar(POR_ID, id).stream().findFirst();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Pedido> findAll() throws SQLException {
        return buscar(TODOS);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Pedido> findPendienteByCliente(long clienteId) throws SQLException {
        return buscar(PENDIENTE_POR_CLIENTE, clienteId).stream().findFirst();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Pedido> findByCliente(long clienteId) throws SQLException {
        return buscar(POR_CLIENTE, clienteId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Pedido> findByEstado(EstadoPedido estado) throws SQLException {
        return buscar(POR_ESTADO, estado.name());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<LineaPedido> findLineasByPedido(long pedidoId) throws SQLException {
        Map<Long, Producto> productos = leerProductos();
        try (Connection conn = DatabaseConf.getConnection()) {
            return List.copyOf(leerLineas(conn, POR_ID, productos, pedidoId).getOrDefault(pedidoId, List.of()));
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * Guarda estado, total y método de pago. Las líneas se guardan con {@link #addLinea} y se borran
     * con {@link #removeLinea}. Una sola sentencia: no hace falta transacción.
     */
    @Override
    public void update(Pedido pedido) throws SQLException {
        ejecutar(UPDATE, pedido.getEstado().name(), pedido.getPrecioTotal(),
                metodoPagoAColumna(pedido.getPagable()), pedido.getId());
    }

    /**
     * {@inheritDoc}
     * <p>
     * Sus líneas se borran con él ({@code ON DELETE CASCADE}).
     */
    @Override
    public void delete(long id) throws SQLException {
        ejecutar(DELETE, id);
    }

    /**
     * {@inheritDoc}
     * <p>
     * Si el pedido todavía no está guardado (id 0), {@link #save} lo guarda con todas sus líneas, entre
     * ellas esta. Si ya lo está, se guardan la línea y su total nuevo.
     */
    @Override
    public void addLinea(LineaPedido linea) throws SQLException {
        Pedido pedido = pedidoDe(linea);
        if (pedido.getId() == 0) {
            save(pedido);
        } else {
            insertarLineaYTotal(pedido, linea);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void removeLinea(Pedido pedido, LineaPedido linea) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            ejecutar(conn, DELETE_LINEA, linea.getId(), pedido.getId());
            ejecutar(conn, UPDATE_TOTAL, pedido.getPrecioTotal(), pedido.getId());
        });
    }

    /**
     * Inserta la fila del pedido. El estado no va en el INSERT (MySQL pone PENDIENTE por defecto)
     * y el método de pago tampoco (queda NULL hasta pagar).
     *
     * @param conn   conexión de la transacción
     * @param pedido pedido a guardar
     * @return el id generado
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static long insertarPedido(Connection conn, Pedido pedido) throws SQLException {
        return insertar(conn, INSERT_PEDIDO, new Timestamp(pedido.getFecha().getTime()), pedido.getPrecioTotal(),
                pedido.getCliente().getId());
    }

    /**
     * Inserta una línea. El tamaño es NULL en la pasta. Tamaño y precio se copian: son los del momento de pedirla.
     *
     * @param conn     conexión de la transacción
     * @param pedidoId id del pedido al que pertenece
     * @param linea    línea a guardar
     * @return el id generado
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static long insertarLinea(Connection conn, long pedidoId, LineaPedido linea) throws SQLException {
        return insertar(conn, INSERT_LINEA, pedidoId, linea.getProducto().getId(), linea.getCantidad(),
                linea.getSize().map(Size::name).orElse(null), linea.getPrecioUnitario());
    }

    /**
     * Pone a cada línea el id que generó MySQL, en el mismo orden.
     *
     * @param lineas líneas del pedido
     * @param ids    ids generados, en el mismo orden que las líneas
     */
    private static void ponerIds(List<LineaPedido> lineas, List<Long> ids) {
        for (int i = 0; i < lineas.size(); i++) {
            lineas.get(i).setId(ids.get(i));
        }
    }

    /**
     * Devuelve el pedido de la línea: tiene que haberse añadido antes con {@code Pedido.agregarLinea}.
     *
     * @param linea línea a guardar
     * @return su pedido
     * @throws IllegalArgumentException si la línea es {@code null} o no está en ningún pedido
     */
    private static Pedido pedidoDe(LineaPedido linea) {
        if (linea == null) {
            throw new IllegalArgumentException("La línea de pedido no puede ser null");
        }
        if (linea.getPedido() == null) {
            throw new IllegalArgumentException("La línea tiene que estar añadida a un pedido antes de guardarla");
        }
        return linea.getPedido();
    }

    /**
     * Guarda una línea en un pedido ya guardado y actualiza su total. Van juntos en una transacción:
     * si uno falla, el otro tampoco se guarda.
     *
     * @param pedido pedido ya guardado (con el total ya recalculado)
     * @param linea  línea nueva
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void insertarLineaYTotal(Pedido pedido, LineaPedido linea) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long idLinea = insertarLinea(conn, pedido.getId(), linea);
            ejecutar(conn, UPDATE_TOTAL, pedido.getPrecioTotal(), pedido.getId());
            linea.setId(idLinea);
        });
    }

    /**
     * Lee pedidos con dos consultas, se lea uno o se lean todos: líneas y pedidos (con su cliente).
     * Los productos se leen antes con su DAO.
     *
     * @param filtro     qué pedidos leer
     * @param parametros valores de los {@code ?} del filtro
     * @return los pedidos encontrados, ordenados por id
     * @throws SQLException si falla el acceso a la base de datos
     */
    private List<Pedido> buscar(Filtro filtro, Object... parametros) throws SQLException {
        Map<Long, Producto> productos = leerProductos();
        try (Connection conn = DatabaseConf.getConnection()) {
            Map<Long, List<LineaPedido>> lineas = leerLineas(conn, filtro, productos, parametros);
            return leerPedidos(conn, filtro, lineas, parametros);
        }
    }

    /**
     * Lee el catálogo entero de una vez, en vez de un producto por cada línea.
     *
     * @return los productos indexados por id
     * @throws SQLException si falla el acceso a la base de datos
     */
    private Map<Long, Producto> leerProductos() throws SQLException {
        Map<Long, Producto> porId = new HashMap<>();
        for (Producto producto : productoDao.findAll()) {
            porId.put(producto.getId(), producto);
        }
        return porId;
    }

    /**
     * Lee las líneas y las agrupa por pedido. Ordenadas por id: cada pedido recupera sus líneas en el
     * orden en que se añadieron.
     *
     * @param conn       conexión abierta
     * @param filtro     qué líneas leer
     * @param productos  catálogo indexado por id, para poner el producto de cada línea
     * @param parametros valores de los {@code ?} del filtro
     * @return las líneas de cada pedido, por id de pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Map<Long, List<LineaPedido>> leerLineas(Connection conn, Filtro filtro, Map<Long, Producto> productos,
                                                           Object... parametros) throws SQLException {
        Map<Long, List<LineaPedido>> porPedido = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_LINEAS + filtro.lineas() + " ORDER BY id")) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    porPedido.computeIfAbsent(rs.getLong("pedido_id"), id -> new ArrayList<>())
                            .add(mapearLinea(rs, productos));
                }
            }
        }
        return porPedido;
    }

    /**
     * Lee los pedidos con su cliente (JOIN) y les pone sus líneas.
     *
     * @param conn       conexión abierta
     * @param filtro     qué pedidos leer
     * @param lineas     líneas de cada pedido, por id de pedido
     * @param parametros valores de los {@code ?} del filtro
     * @return los pedidos, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static List<Pedido> leerPedidos(Connection conn, Filtro filtro, Map<Long, List<LineaPedido>> lineas,
                                            Object... parametros) throws SQLException {
        List<Pedido> pedidos = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_PEDIDOS + filtro.pedidos() + " ORDER BY p.id")) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pedidos.add(mapearPedido(rs, lineas.getOrDefault(rs.getLong("id"), List.of())));
                }
            }
        }
        // Copia que no se puede modificar: quien la recibe no puede cambiar la lista
        return List.copyOf(pedidos);
    }

    /**
     * Crea una línea con la fila actual. El precio es el que se guardó al pedirla, no el que tenga ahora el producto.
     *
     * @param rs        resultado colocado en la fila
     * @param productos catálogo indexado por id
     * @return la línea leída
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static LineaPedido mapearLinea(ResultSet rs, Map<Long, Producto> productos) throws SQLException {
        String size = rs.getString("size");
        return new LineaPedido(
                rs.getLong("id"),
                rs.getInt("cantidad"),
                productos.get(rs.getLong("producto_id")),
                size == null ? null : Size.valueOf(size),
                rs.getBigDecimal("precio_unitario"));
    }

    /**
     * Crea un pedido (con su cliente) con la fila actual.
     *
     * @param rs     resultado colocado en la fila
     * @param lineas líneas del pedido
     * @return el pedido leído
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Pedido mapearPedido(ResultSet rs, List<LineaPedido> lineas) throws SQLException {
        Cliente cliente = new Cliente(
                rs.getLong("cliente_id"),
                rs.getString("dni"),
                rs.getString("nombre"),
                rs.getString("direccion"),
                rs.getString("telefono"),
                rs.getString("email"),
                rs.getString("password"));
        return new Pedido(
                rs.getLong("id"),
                new Date(rs.getTimestamp("fecha").getTime()),
                cliente,
                EstadoPedido.valueOf(rs.getString("estado")),
                rs.getBigDecimal("precio_total"),
                lineas,
                columnaAMetodoPago(rs.getString("metodo_pago")));
    }

    /**
     * Convierte el método de pago en el valor de la columna {@code metodo_pago}. Un pedido sin pagar
     * (pendiente o cancelado) no tiene método de pago: la columna queda NULL. {@link Pagable} es
     * {@code sealed}: solo puede ser tarjeta o efectivo, así que no hace falta {@code default}.
     *
     * @param metodoPago método de pago, o {@code null}
     * @return "TARJETA", "EFECTIVO" o {@code null}
     */
    private static String metodoPagoAColumna(Pagable metodoPago) {
        return switch (metodoPago) {
            case null -> null;
            case PagoConTarjeta tarjeta -> "TARJETA";
            case PagoEnEfectivo efectivo -> "EFECTIVO";
        };
    }

    /**
     * Convierte el valor de la columna {@code metodo_pago} en el método de pago. El ENUM de MySQL solo
     * admite TARJETA o EFECTIVO: el {@code default} no debería ejecutarse nunca.
     *
     * @param metodoPago valor de la columna, o {@code null}
     * @return el método de pago, o {@code null} si el pedido no se ha pagado
     * @throws SQLException si la columna tiene un valor desconocido
     */
    private static Pagable columnaAMetodoPago(String metodoPago) throws SQLException {
        return switch (metodoPago) {
            case null -> null;
            case "TARJETA" -> new PagoConTarjeta();
            case "EFECTIVO" -> new PagoEnEfectivo();
            default -> throw new SQLException("Método de pago desconocido en la base de datos: " + metodoPago);
        };
    }
}
