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
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    // Lo que se anade a las dos consultas para leer todos los pedidos, uno por id, los de un cliente, los de un estado
    // o el pendiente de un cliente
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

    private JdbcPedidoDao() {
    }

    public static JdbcPedidoDao getInstance() {
        return INSTANCIA;
    }

    // El pedido y sus lineas en una transaccion: si una linea falla, tampoco queda el pedido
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

    @Override
    public Optional<Pedido> findById(long id) throws SQLException {
        return buscar(POR_ID, id).stream().findFirst();
    }

    @Override
    public List<Pedido> findAll() throws SQLException {
        return buscar(TODOS);
    }

    @Override
    public Optional<Pedido> findPendienteByCliente(long clienteId) throws SQLException {
        return buscar(PENDIENTE_POR_CLIENTE, clienteId).stream().findFirst();
    }

    @Override
    public List<Pedido> findByCliente(long clienteId) throws SQLException {
        return buscar(POR_CLIENTE, clienteId);
    }

    @Override
    public List<Pedido> findByEstado(EstadoPedido estado) throws SQLException {
        return buscar(POR_ESTADO, estado.name());
    }

    @Override
    public List<LineaPedido> findLineasByPedido(long pedidoId) throws SQLException {
        Map<Long, Producto> productos = leerProductos();
        try (Connection conn = DatabaseConf.getConnection()) {
            return List.copyOf(leerLineas(conn, POR_ID, productos, pedidoId).getOrDefault(pedidoId, List.of()));
        }
    }

    // Estado, total y metodo de pago: las lineas se guardan con addLinea y se borran con removeLinea.
    // Una sola sentencia: no hace falta transaccion
    @Override
    public void update(Pedido pedido) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            ejecutar(conn, UPDATE, pedido.getEstado().name(), pedido.getPrecioTotal(),
                    metodoPagoAColumna(pedido.getPagable()), pedido.getId());
        }
    }

    @Override
    public void delete(long id) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            ejecutar(conn, DELETE, id);
        }
    }

    // Si el pedido todavia no esta guardado (id 0), save lo guarda con sus lineas, entre ellas esta, en una transaccion.
    // Si ya lo esta, se guardan la linea y su total nuevo
    @Override
    public void addLinea(LineaPedido linea) throws SQLException {
        Pedido pedido = pedidoDe(linea);
        if (pedido.getId() == 0) {
            save(pedido);
        } else {
            insertarLineaYTotal(pedido, linea);
        }
    }

    @Override
    public void removeLinea(Pedido pedido, LineaPedido linea) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            ejecutar(conn, DELETE_LINEA, linea.getId(), pedido.getId());
            ejecutar(conn, UPDATE_TOTAL, pedido.getPrecioTotal(), pedido.getId());
        });
    }

    private static long insertarPedido(Connection conn, Pedido pedido) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_PEDIDO, Statement.RETURN_GENERATED_KEYS)) {
            ps.setTimestamp(1, new Timestamp(pedido.getFecha().getTime()));
            ps.setBigDecimal(2, pedido.getPrecioTotal());
            ps.setLong(3, pedido.getCliente().getId());
            ps.executeUpdate();
            return leerIdGenerado(ps);
        }
    }

    // El tamano es NULL en la pasta. Tamano y precio se copian: son los del momento de pedirla
    private static long insertarLinea(Connection conn, long pedidoId, LineaPedido linea) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_LINEA, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, pedidoId);
            ps.setLong(2, linea.getProducto().getId());
            ps.setInt(3, linea.getCantidad());
            ps.setString(4, linea.getSize().map(Size::name).orElse(null));
            ps.setBigDecimal(5, linea.getPrecioUnitario());
            ps.executeUpdate();
            return leerIdGenerado(ps);
        }
    }

    private static void ponerIds(List<LineaPedido> lineas, List<Long> ids) {
        for (int i = 0; i < lineas.size(); i++) {
            lineas.get(i).setId(ids.get(i));
        }
    }

    // El pedido asociado sale de la propia linea: tiene que haberse anadido antes con Pedido.agregarLinea
    private static Pedido pedidoDe(LineaPedido linea) {
        if (linea == null) {
            throw new IllegalArgumentException("La línea de pedido no puede ser null");
        }
        if (linea.getPedido() == null) {
            throw new IllegalArgumentException("La línea tiene que estar añadida a un pedido antes de guardarla");
        }
        return linea.getPedido();
    }

    // La linea y el total nuevo van juntos: si uno falla, el otro tampoco se guarda
    private static void insertarLineaYTotal(Pedido pedido, LineaPedido linea) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long idLinea = insertarLinea(conn, pedido.getId(), linea);
            ejecutar(conn, UPDATE_TOTAL, pedido.getPrecioTotal(), pedido.getId());
            linea.setId(idLinea);
        });
    }

    // Dos consultas, se lea uno o se lean todos: lineas y pedidos (con su cliente). Los productos, de su DAO
    private List<Pedido> buscar(Filtro filtro, Object... parametros) throws SQLException {
        Map<Long, Producto> productos = leerProductos();
        try (Connection conn = DatabaseConf.getConnection()) {
            Map<Long, List<LineaPedido>> lineas = leerLineas(conn, filtro, productos, parametros);
            return leerPedidos(conn, filtro, lineas, parametros);
        }
    }

    // El catalogo entero en tres consultas, en vez de una por cada linea
    private Map<Long, Producto> leerProductos() throws SQLException {
        Map<Long, Producto> porId = new HashMap<>();
        for (Producto producto : productoDao.findAll()) {
            porId.put(producto.getId(), producto);
        }
        return porId;
    }

    // Ordenadas por id: cada pedido recupera sus lineas en el orden en que se anadieron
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

    // El precio es el que se guardo al pedirla, no el que tenga ahora el producto
    private static LineaPedido mapearLinea(ResultSet rs, Map<Long, Producto> productos) throws SQLException {
        String size = rs.getString("size");
        return new LineaPedido(
                rs.getLong("id"),
                rs.getInt("cantidad"),
                productos.get(rs.getLong("producto_id")),
                size == null ? null : Size.valueOf(size),
                rs.getBigDecimal("precio_unitario"));
    }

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

    // Un pedido sin pagar (pendiente o cancelado) no tiene metodo de pago: la columna queda NULL
    private static String metodoPagoAColumna(Pagable metodoPago) {
        return switch (metodoPago) {
            case null -> null;
            case PagoConTarjeta tarjeta -> "TARJETA";
            case PagoEnEfectivo efectivo -> "EFECTIVO";
            default -> throw new IllegalArgumentException(
                    "Método de pago desconocido: " + metodoPago.getClass().getSimpleName());
        };
    }

    // El ENUM de MySQL solo admite TARJETA o EFECTIVO: el default no deberia llegar a ejecutarse nunca
    private static Pagable columnaAMetodoPago(String metodoPago) throws SQLException {
        return switch (metodoPago) {
            case null -> null;
            case "TARJETA" -> new PagoConTarjeta();
            case "EFECTIVO" -> new PagoEnEfectivo();
            default -> throw new SQLException("Método de pago desconocido en la base de datos: " + metodoPago);
        };
    }

    private static void ejecutar(Connection conn, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            ps.executeUpdate();
        }
    }

    private static void asignarParametros(PreparedStatement ps, Object... parametros) throws SQLException {
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
    }

    private static long leerIdGenerado(PreparedStatement ps) throws SQLException {
        try (ResultSet claves = ps.getGeneratedKeys()) {
            if (!claves.next()) {
                throw new SQLException("MySQL no ha devuelto el id generado");
            }
            return claves.getLong(1);
        }
    }
}
