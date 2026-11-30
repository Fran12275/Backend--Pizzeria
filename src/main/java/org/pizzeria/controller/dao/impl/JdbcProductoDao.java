package org.pizzeria.controller.dao.impl;

import org.pizzeria.controller.dao.ProductoDao;
import org.pizzeria.model.product.Bebida;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Pasta;
import org.pizzeria.model.product.Pizza;
import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;
import org.pizzeria.utils.DatabaseConf;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Herencia Joined: los datos comunes en producto y los de cada tipo en pizza, pasta o bebida, con el mismo id
public final class JdbcProductoDao implements ProductoDao {

    // Singleton: la unica instancia se crea al cargar la clase, asi no hay problemas con varios hilos
    private static final JdbcProductoDao INSTANCIA = new JdbcProductoDao();

    // Los datos siempre van como parametros "?" del PreparedStatement, nunca pegados al SQL: asi se evita la inyeccion SQL
    private static final String INSERT_PRODUCTO = "INSERT INTO producto (nombre) VALUES (?)";
    private static final String INSERT_PIZZA = "INSERT INTO pizza (id, vegano) VALUES (?, ?)";
    private static final String INSERT_PASTA = "INSERT INTO pasta (id, precio, vegano) VALUES (?, ?, ?)";
    private static final String INSERT_BEBIDA = "INSERT INTO bebida (id) VALUES (?)";
    private static final String INSERT_CONFIGURACION =
            "INSERT INTO configuracion (producto_id, size, precio) VALUES (?, ?, ?)";
    private static final String INSERT_INGREDIENTE =
            "INSERT INTO producto_ingrediente (producto_id, ingrediente_id) VALUES (?, ?)";

    private static final String UPDATE_PRODUCTO = "UPDATE producto SET nombre = ? WHERE id = ?";
    private static final String UPDATE_PIZZA = "UPDATE pizza SET vegano = ? WHERE id = ?";
    private static final String UPDATE_PASTA = "UPDATE pasta SET precio = ?, vegano = ? WHERE id = ?";
    private static final String DELETE_CONFIGURACIONES = "DELETE FROM configuracion WHERE producto_id = ?";
    private static final String DELETE_INGREDIENTES = "DELETE FROM producto_ingrediente WHERE producto_id = ?";
    // Con la fila de producto se borran tambien su fila de pizza, pasta o bebida, sus tamanos y sus ingredientes (CASCADE)
    private static final String DELETE = "DELETE FROM producto WHERE id = ?";
    // Basta con encontrar una linea de pedido: LIMIT 1 para no seguir buscando
    private static final String SELECT_EN_USO = "SELECT 1 FROM linea_pedido WHERE producto_id = ? LIMIT 1";

    // Sin columna tipo: la subtabla que tiene fila (LEFT JOIN) dice si es pizza, pasta o bebida
    private static final String SELECT_PRODUCTOS = """
            SELECT p.id, p.nombre,
                   pz.id AS pizza_id, pz.vegano AS pizza_vegano,
                   pa.id AS pasta_id, pa.precio AS pasta_precio, pa.vegano AS pasta_vegano,
                   b.id AS bebida_id
            FROM producto p
            LEFT JOIN pizza pz ON pz.id = p.id
            LEFT JOIN pasta pa ON pa.id = p.id
            LEFT JOIN bebida b ON b.id = p.id""";
    private static final String SELECT_CONFIGURACIONES = "SELECT producto_id, size, precio FROM configuracion";
    // Los ingredientes de los productos en una sola consulta: el JOIN trae el nombre y el stock de cada uno
    private static final String SELECT_INGREDIENTES = """
            SELECT pi.producto_id, i.id, i.nombre, i.stock
            FROM producto_ingrediente pi
            JOIN ingrediente i ON i.id = pi.ingrediente_id""";

    // Lo que se anade a cada una de las tres consultas para leer todos, uno por id o uno por nombre
    private record Filtro(String productos, String configuraciones, String ingredientes) {
    }

    private static final Filtro TODOS = new Filtro("", "", "");
    private static final Filtro POR_ID = new Filtro(
            " WHERE p.id = ?",
            " WHERE producto_id = ?",
            " WHERE pi.producto_id = ?");
    // MySQL compara los textos sin distinguir mayusculas (utf8mb4_0900_ai_ci): MARGARITA encuentra a Margarita
    private static final Filtro POR_NOMBRE = new Filtro(
            " WHERE p.nombre = ?",
            " WHERE producto_id = (SELECT id FROM producto WHERE nombre = ?)",
            " WHERE pi.producto_id = (SELECT id FROM producto WHERE nombre = ?)");

    private JdbcProductoDao() {
    }

    public static JdbcProductoDao getInstance() {
        return INSTANCIA;
    }

    // Producto, subtabla, tamanos e ingredientes en una transaccion: si algo falla no queda nada a medias
    @Override
    public void save(Producto producto) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long id = insertarProducto(conn, producto);
            insertarSubtabla(conn, id, producto);
            insertarConfiguraciones(conn, id, producto);
            insertarIngredientes(conn, id, producto);
            // Lo ultimo: si el producto ya tenia id, setId lanza IllegalStateException y el rollback lo deshace todo
            producto.setId(id);
        });
    }

    @Override
    public Optional<Producto> findById(long id) throws SQLException {
        return buscar(POR_ID, id).stream().findFirst();
    }

    @Override
    public List<Producto> findAll() throws SQLException {
        return buscar(TODOS);
    }

    @Override
    public Optional<Producto> findByNombre(String nombre) throws SQLException {
        return buscar(POR_NOMBRE, nombre).stream().findFirst();
    }

    @Override
    public List<Ingrediente> findIngredientesByProducto(long productoId) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            return List.copyOf(leerIngredientes(conn, POR_ID, productoId).getOrDefault(productoId, List.of()));
        }
    }

    @Override
    public boolean estaEnUso(long id) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_EN_USO)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // El tipo no cambia (lo comprueba el controlador). Tamanos e ingredientes se sustituyen enteros, en la misma transaccion
    @Override
    public void update(Producto producto) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long id = producto.getId();
            ejecutar(conn, UPDATE_PRODUCTO, producto.getNombre(), id);
            actualizarSubtabla(conn, producto);
            ejecutar(conn, DELETE_CONFIGURACIONES, id);
            insertarConfiguraciones(conn, id, producto);
            ejecutar(conn, DELETE_INGREDIENTES, id);
            insertarIngredientes(conn, id, producto);
        });
    }

    // Una sola sentencia (el resto lo borra el CASCADE): no hace falta transaccion
    @Override
    public void delete(long id) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            ejecutar(conn, DELETE, id);
        }
    }

    private static long insertarProducto(Connection conn, Producto producto) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_PRODUCTO, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, producto.getNombre());
            ps.executeUpdate();
            return leerIdGenerado(ps);
        }
    }

    private static void insertarSubtabla(Connection conn, long id, Producto producto) throws SQLException {
        switch (producto) {
            case Pizza pizza -> ejecutar(conn, INSERT_PIZZA, id, pizza.isVegano());
            case Pasta pasta -> ejecutar(conn, INSERT_PASTA, id, pasta.getPrecio(), pasta.isVegano());
            case Bebida bebida -> ejecutar(conn, INSERT_BEBIDA, id);
            default -> throw new IllegalArgumentException("Tipo de producto desconocido: " + producto.getTipo());
        }
    }

    // La bebida solo tiene el id en su tabla: no hay nada que cambiar
    private static void actualizarSubtabla(Connection conn, Producto producto) throws SQLException {
        if (producto instanceof Pizza pizza) {
            ejecutar(conn, UPDATE_PIZZA, pizza.isVegano(), pizza.getId());
        } else if (producto instanceof Pasta pasta) {
            ejecutar(conn, UPDATE_PASTA, pasta.getPrecio(), pasta.isVegano(), pasta.getId());
        }
    }

    private static void insertarConfiguraciones(Connection conn, long productoId, Producto producto) throws SQLException {
        for (Map.Entry<Size, BigDecimal> configuracion : configuracionesDe(producto).entrySet()) {
            ejecutar(conn, INSERT_CONFIGURACION, productoId, configuracion.getKey().name(), configuracion.getValue());
        }
    }

    // Si un ingrediente no esta en la tabla ingrediente, la clave foranea lo rechaza y la transaccion se deshace
    private static void insertarIngredientes(Connection conn, long productoId, Producto producto) throws SQLException {
        for (Ingrediente ingrediente : ingredientesDe(producto)) {
            ejecutar(conn, INSERT_INGREDIENTE, productoId, ingrediente.getId());
        }
    }

    // La pasta no tiene tamanos: solo un precio, que va en su tabla
    private static Map<Size, BigDecimal> configuracionesDe(Producto producto) {
        return switch (producto) {
            case Pizza pizza -> pizza.getConfiguraciones();
            case Bebida bebida -> bebida.getConfiguraciones();
            default -> Map.of();
        };
    }

    // La bebida no tiene ingredientes
    private static List<Ingrediente> ingredientesDe(Producto producto) {
        return switch (producto) {
            case Pizza pizza -> pizza.getIngredientes();
            case Pasta pasta -> pasta.getIngredientes();
            default -> List.of();
        };
    }

    // Tres consultas, se lea uno o se lean todos: tamanos, ingredientes y productos. Asi no hay una consulta por producto
    private static List<Producto> buscar(Filtro filtro, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            Map<Long, Map<Size, BigDecimal>> configuraciones = leerConfiguraciones(conn, filtro, parametros);
            Map<Long, List<Ingrediente>> ingredientes = leerIngredientes(conn, filtro, parametros);
            return leerProductos(conn, filtro, parametros, configuraciones, ingredientes);
        }
    }

    private static Map<Long, Map<Size, BigDecimal>> leerConfiguraciones(Connection conn, Filtro filtro, Object... parametros)
            throws SQLException {
        Map<Long, Map<Size, BigDecimal>> porProducto = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_CONFIGURACIONES + filtro.configuraciones())) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    porProducto.computeIfAbsent(rs.getLong("producto_id"), id -> new EnumMap<>(Size.class))
                            .put(Size.valueOf(rs.getString("size")), rs.getBigDecimal("precio"));
                }
            }
        }
        return porProducto;
    }

    // Ordenados por pi.id: cada producto recupera sus ingredientes en el orden en que se guardaron
    private static Map<Long, List<Ingrediente>> leerIngredientes(Connection conn, Filtro filtro, Object... parametros)
            throws SQLException {
        Map<Long, List<Ingrediente>> porProducto = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                SELECT_INGREDIENTES + filtro.ingredientes() + " ORDER BY pi.id")) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    porProducto.computeIfAbsent(rs.getLong("producto_id"), id -> new ArrayList<>())
                            .add(new Ingrediente(rs.getLong("id"), rs.getString("nombre"), rs.getInt("stock")));
                }
            }
        }
        return porProducto;
    }

    private static List<Producto> leerProductos(Connection conn, Filtro filtro, Object[] parametros,
                                                Map<Long, Map<Size, BigDecimal>> configuraciones,
                                                Map<Long, List<Ingrediente>> ingredientes) throws SQLException {
        List<Producto> productos = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_PRODUCTOS + filtro.productos() + " ORDER BY p.id")) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    productos.add(mapear(rs, configuraciones.get(id), ingredientes.get(id)));
                }
            }
        }
        // Copia que no se puede modificar: quien la recibe no puede cambiar la lista
        return List.copyOf(productos);
    }

    // La subtabla que tiene fila dice el tipo
    private static Producto mapear(ResultSet rs, Map<Size, BigDecimal> configuraciones, List<Ingrediente> ingredientes)
            throws SQLException {
        long id = rs.getLong("id");
        String nombre = rs.getString("nombre");
        if (rs.getObject("pizza_id") != null) {
            Pizza pizza = new Pizza(id, nombre, configuraciones, ingredientes);
            pizza.setVegano(rs.getBoolean("pizza_vegano"));
            return pizza;
        }
        if (rs.getObject("pasta_id") != null) {
            Pasta pasta = new Pasta(id, nombre, rs.getBigDecimal("pasta_precio"), ingredientes);
            pasta.setVegano(rs.getBoolean("pasta_vegano"));
            return pasta;
        }
        if (rs.getObject("bebida_id") != null) {
            return new Bebida(id, nombre, configuraciones);
        }
        throw new SQLException("El producto " + id + " no tiene fila en pizza, pasta ni bebida");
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
                throw new SQLException("MySQL no ha devuelto el id del producto guardado");
            }
            return claves.getLong(1);
        }
    }
}
