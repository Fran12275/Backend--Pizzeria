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
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.pizzeria.controller.dao.impl.JdbcUtils.asignarParametros;
import static org.pizzeria.controller.dao.impl.JdbcUtils.consultar;
import static org.pizzeria.controller.dao.impl.JdbcUtils.ejecutar;
import static org.pizzeria.controller.dao.impl.JdbcUtils.existe;
import static org.pizzeria.controller.dao.impl.JdbcUtils.insertar;

/**
 * Implementación JDBC de {@link ProductoDao}.
 * <p>
 * Herencia <i>Joined</i>: los datos comunes en {@code producto} y los de cada tipo en {@code pizza},
 * {@code pasta} o {@code bebida}, con el mismo id. Los precios por tamaño van en {@code configuracion}
 * y los ingredientes en {@code producto_ingrediente}.
 * <p>
 * Para leer, una sola consulta con LEFT JOIN trae el producto con su subtabla, tamaños e ingredientes.
 * Para escribir, todas las tablas se tocan en una transacción.
 * <p>
 * Es un singleton: la única instancia se crea al cargar la clase.
 */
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

    // El producto con su subtabla, sus tamanos y sus ingredientes en una sola consulta. Sin columna tipo: la subtabla
    // que tiene fila (LEFT JOIN) dice si es pizza, pasta o bebida. Sale una fila por cada combinacion de tamano e ingrediente
    private static final String SELECT_PRODUCTOS = """
            SELECT p.id, p.nombre,
                   pz.id AS pizza_id, pz.vegano AS pizza_vegano,
                   pa.id AS pasta_id, pa.precio AS pasta_precio, pa.vegano AS pasta_vegano,
                   b.id AS bebida_id,
                   c.size, c.precio AS configuracion_precio,
                   i.id AS ingrediente_id, i.nombre AS ingrediente_nombre, i.stock AS ingrediente_stock
            FROM producto p
            LEFT JOIN pizza pz ON pz.id = p.id
            LEFT JOIN pasta pa ON pa.id = p.id
            LEFT JOIN bebida b ON b.id = p.id
            LEFT JOIN configuracion c ON c.producto_id = p.id
            LEFT JOIN producto_ingrediente pi ON pi.producto_id = p.id
            LEFT JOIN ingrediente i ON i.id = pi.ingrediente_id""";
    // Las filas de cada producto, seguidas; y sus ingredientes, en el orden en que se guardaron
    private static final String ORDEN = " ORDER BY p.id, pi.id";
    // Solo los ingredientes de un producto, tambien en una sola consulta: el JOIN trae el nombre y el stock de cada uno
    private static final String SELECT_INGREDIENTES = """
            SELECT i.id, i.nombre, i.stock
            FROM producto_ingrediente pi
            JOIN ingrediente i ON i.id = pi.ingrediente_id
            WHERE pi.producto_id = ?
            ORDER BY pi.id""";

    // Lo que se anade a la consulta para leer todos, uno por id o uno por nombre
    private static final String TODOS = "";
    private static final String POR_ID = " WHERE p.id = ?";
    // MySQL compara los textos sin distinguir mayusculas (utf8mb4_0900_ai_ci): MARGARITA encuentra a Margarita
    private static final String POR_NOMBRE = " WHERE p.nombre = ?";

    /**
     * Constructor privado: se usa la instancia única de {@link #getInstance()}.
     */
    private JdbcProductoDao() {
    }

    /**
     * @return la única instancia del DAO (singleton)
     */
    public static JdbcProductoDao getInstance() {
        return INSTANCIA;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Producto, subtabla, tamaños e ingredientes en una transacción: si algo falla no queda nada a medias.
     * El id se pone lo último: si el producto ya tenía id, el rollback lo deshace todo.
     */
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

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Producto> findById(long id) throws SQLException {
        return buscar(POR_ID, id).stream().findFirst();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Producto> findAll() throws SQLException {
        return buscar(TODOS);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Producto> findByNombre(String nombre) throws SQLException {
        return buscar(POR_NOMBRE, nombre).stream().findFirst();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Ingrediente> findIngredientesByProducto(long productoId) throws SQLException {
        return consultar(SELECT_INGREDIENTES,
                rs -> new Ingrediente(rs.getLong("id"), rs.getString("nombre"), rs.getInt("stock")),
                productoId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean estaEnUso(long id) throws SQLException {
        return existe(SELECT_EN_USO, id);
    }

    /**
     * {@inheritDoc}
     * <p>
     * El tipo no cambia (lo comprueba el controlador). Tamaños e ingredientes se borran y se vuelven
     * a insertar enteros, en la misma transacción.
     */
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

    /**
     * {@inheritDoc}
     * <p>
     * Una sola sentencia: su fila de pizza, pasta o bebida, sus tamaños y sus ingredientes se borran
     * solos ({@code ON DELETE CASCADE}), así que no hace falta transacción.
     */
    @Override
    public void delete(long id) throws SQLException {
        ejecutar(DELETE, id);
    }

    /**
     * Inserta la fila común en {@code producto}.
     *
     * @param conn     conexión de la transacción
     * @param producto producto a guardar
     * @return el id generado
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static long insertarProducto(Connection conn, Producto producto) throws SQLException {
        return insertar(conn, INSERT_PRODUCTO, producto.getNombre());
    }

    /**
     * Inserta la fila de su tipo en {@code pizza}, {@code pasta} o {@code bebida}, con el mismo id.
     *
     * @param conn     conexión de la transacción
     * @param id       id del producto
     * @param producto producto a guardar
     * @throws IllegalArgumentException si el tipo de producto no se conoce
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void insertarSubtabla(Connection conn, long id, Producto producto) throws SQLException {
        switch (producto) {
            case Pizza pizza -> ejecutar(conn, INSERT_PIZZA, id, pizza.isVegano());
            case Pasta pasta -> ejecutar(conn, INSERT_PASTA, id, pasta.getPrecio(), pasta.isVegano());
            case Bebida bebida -> ejecutar(conn, INSERT_BEBIDA, id);
            default -> throw new IllegalArgumentException("Tipo de producto desconocido: " + producto.getTipo());
        }
    }

    /**
     * Actualiza los datos propios del tipo (vegano y, en la pasta, el precio).
     * La bebida solo tiene el id en su tabla: no hay nada que cambiar.
     *
     * @param conn     conexión de la transacción
     * @param producto producto con los datos nuevos
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void actualizarSubtabla(Connection conn, Producto producto) throws SQLException {
        if (producto instanceof Pizza pizza) {
            ejecutar(conn, UPDATE_PIZZA, pizza.isVegano(), pizza.getId());
        } else if (producto instanceof Pasta pasta) {
            ejecutar(conn, UPDATE_PASTA, pasta.getPrecio(), pasta.isVegano(), pasta.getId());
        }
    }

    /**
     * Inserta una fila en {@code configuracion} por cada tamaño con su precio.
     *
     * @param conn       conexión de la transacción
     * @param productoId id del producto
     * @param producto   pizza o bebida (la pasta no tiene tamaños y no inserta nada)
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void insertarConfiguraciones(Connection conn, long productoId, Producto producto) throws SQLException {
        for (Map.Entry<Size, BigDecimal> configuracion : configuracionesDe(producto).entrySet()) {
            ejecutar(conn, INSERT_CONFIGURACION, productoId, configuracion.getKey().name(), configuracion.getValue());
        }
    }

    /**
     * Inserta una fila en {@code producto_ingrediente} por cada ingrediente. Si un ingrediente no está
     * en la tabla {@code ingrediente}, la clave foránea lo rechaza y la transacción se deshace.
     *
     * @param conn       conexión de la transacción
     * @param productoId id del producto
     * @param producto   pizza o pasta (la bebida no tiene ingredientes)
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void insertarIngredientes(Connection conn, long productoId, Producto producto) throws SQLException {
        for (Ingrediente ingrediente : ingredientesDe(producto)) {
            ejecutar(conn, INSERT_INGREDIENTE, productoId, ingrediente.getId());
        }
    }

    /**
     * @param producto producto del que se quieren los tamaños
     * @return los precios por tamaño de una pizza o una bebida; vacío para la pasta, que tiene un solo precio en su tabla
     */
    private static Map<Size, BigDecimal> configuracionesDe(Producto producto) {
        return switch (producto) {
            case Pizza pizza -> pizza.getConfiguraciones();
            case Bebida bebida -> bebida.getConfiguraciones();
            default -> Map.of();
        };
    }

    /**
     * @param producto producto del que se quieren los ingredientes
     * @return los ingredientes de una pizza o una pasta; vacía para la bebida
     */
    private static List<Ingrediente> ingredientesDe(Producto producto) {
        return switch (producto) {
            case Pizza pizza -> pizza.getIngredientes();
            case Pasta pasta -> pasta.getIngredientes();
            default -> List.of();
        };
    }

    /**
     * Lee productos con una sola consulta, se lea uno o se lean todos: producto, subtabla, tamaños
     * e ingredientes llegan juntos (JOIN).
     *
     * @param filtro     WHERE que se añade a la consulta ({@code TODOS}, {@code POR_ID} o {@code POR_NOMBRE})
     * @param parametros valores de los {@code ?} del filtro
     * @return los productos encontrados
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static List<Producto> buscar(String filtro, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_PRODUCTOS + filtro + ORDEN)) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                return leerProductos(rs);
            }
        }
    }

    /**
     * Cada producto ocupa varias filas seguidas (una por tamaño e ingrediente): se juntan en un
     * {@code ProductoLeido} y después se crea el producto.
     *
     * @param rs resultado de la consulta
     * @return los productos, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static List<Producto> leerProductos(ResultSet rs) throws SQLException {
        Map<Long, ProductoLeido> leidos = new LinkedHashMap<>();
        while (rs.next()) {
            ProductoLeido leido = leidos.get(rs.getLong("id"));
            if (leido == null) {
                leido = new ProductoLeido(rs);
                leidos.put(leido.id, leido);
            }
            leido.anadirFila(rs);
        }
        List<Producto> productos = new ArrayList<>();
        for (ProductoLeido leido : leidos.values()) {
            productos.add(leido.crear());
        }
        // Copia que no se puede modificar: quien la recibe no puede cambiar la lista
        return List.copyOf(productos);
    }

    /**
     * Un producto mientras se leen sus filas. Nombre y subtabla son iguales en todas: se toman de la primera.
     * Tamaños e ingredientes se repiten en varias filas: el {@code EnumMap} y el {@code LinkedHashMap} por id
     * guardan cada uno una sola vez.
     */
    private static final class ProductoLeido {
        private final long id;
        private final String nombre;
        private final boolean esPizza;
        private final boolean esPasta;
        private final boolean esBebida;
        private final boolean vegano;
        private final BigDecimal precioPasta;
        private final Map<Size, BigDecimal> configuraciones = new EnumMap<>(Size.class);
        // Por id y en el orden en que llegan, que es el orden en que se guardaron (ORDER BY pi.id)
        private final Map<Long, Ingrediente> ingredientes = new LinkedHashMap<>();

        /**
         * Lee los datos que son iguales en todas las filas del producto. La subtabla que tiene fila dice
         * el tipo. Solo una de las dos columnas de vegano tiene valor: la otra es NULL ({@code false}).
         *
         * @param rs resultado colocado en la primera fila del producto
         * @throws SQLException si falla el acceso a la base de datos
         */
        private ProductoLeido(ResultSet rs) throws SQLException {
            id = rs.getLong("id");
            nombre = rs.getString("nombre");
            esPizza = rs.getObject("pizza_id") != null;
            esPasta = rs.getObject("pasta_id") != null;
            esBebida = rs.getObject("bebida_id") != null;
            vegano = rs.getBoolean("pizza_vegano") || rs.getBoolean("pasta_vegano");
            precioPasta = rs.getBigDecimal("pasta_precio");
        }

        /**
         * Añade el tamaño y el ingrediente de una fila. La pasta no tiene tamaños y la bebida no tiene
         * ingredientes: en sus filas esas columnas vienen a NULL.
         *
         * @param rs resultado colocado en una fila del producto
         * @throws SQLException si falla el acceso a la base de datos
         */
        private void anadirFila(ResultSet rs) throws SQLException {
            String size = rs.getString("size");
            if (size != null) {
                configuraciones.put(Size.valueOf(size), rs.getBigDecimal("configuracion_precio"));
            }
            long ingredienteId = rs.getLong("ingrediente_id");
            if (!rs.wasNull()) {
                ingredientes.putIfAbsent(ingredienteId, new Ingrediente(ingredienteId,
                        rs.getString("ingrediente_nombre"), rs.getInt("ingrediente_stock")));
            }
        }

        /**
         * Crea la Pizza, Pasta o Bebida con todo lo leído.
         *
         * @return el producto
         * @throws SQLException si el producto no tiene fila en ninguna subtabla
         */
        private Producto crear() throws SQLException {
            List<Ingrediente> listaIngredientes = List.copyOf(ingredientes.values());
            if (esPizza) {
                Pizza pizza = new Pizza(id, nombre, configuraciones, listaIngredientes);
                pizza.setVegano(vegano);
                return pizza;
            }
            if (esPasta) {
                Pasta pasta = new Pasta(id, nombre, precioPasta, listaIngredientes);
                pasta.setVegano(vegano);
                return pasta;
            }
            if (esBebida) {
                return new Bebida(id, nombre, configuraciones);
            }
            throw new SQLException("El producto " + id + " no tiene fila en pizza, pasta ni bebida");
        }
    }
}
