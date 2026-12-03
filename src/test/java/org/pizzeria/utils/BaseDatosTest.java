package org.pizzeria.utils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests de la conexión y las transacciones ({@code DatabaseConf}) y del esquema de la base de datos
 * ({@code EsquemaBaseDatos}): comprueba directamente con SQL
 * que las restricciones de las tablas (NOT NULL, UNIQUE, CHECK, claves foráneas, CASCADE y RESTRICT)
 * funcionan como se espera.
 * <p>
 * Necesita MySQL en marcha con el esquema {@code pizzeria-jdbc} (ver {@code DatabaseConf}).
 * Antes de cada test se borran y se vuelven a crear las tablas, así cada test empieza desde cero.
 * Cada clase {@code @Nested} agrupa los tests de un método; el {@code @DisplayName} de cada test
 * explica qué comprueba.
 */
class BaseDatosTest {

    // Sin direccion ni telefono: al ser opcionales se quedan a NULL
    private static final String INSERTAR_CLIENTE =
            "INSERT INTO cliente (dni, nombre, email, password) VALUES (?, ?, ?, ?)";
    private static final String CONTAR_CLIENTES = "SELECT COUNT(*) FROM cliente";
    private static final String INSERTAR_INGREDIENTE = "INSERT INTO ingrediente (nombre, stock) VALUES (?, ?)";
    private static final String CONTAR_INGREDIENTES = "SELECT COUNT(*) FROM ingrediente";

    @BeforeEach
    void setUp() throws SQLException {
        // Cada test empieza con las tablas vacias
        EsquemaBaseDatos.borrarYCrearTablas();
    }

    private static void insertarCliente(Connection conn, String dni, String nombre, String email, String password)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERTAR_CLIENTE)) {
            ps.setString(1, dni);
            ps.setString(2, nombre);
            ps.setString(3, email);
            ps.setString(4, password);
            ps.executeUpdate();
        }
    }

    private static void insertarCliente(String dni, String nombre, String email, String password) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            insertarCliente(conn, dni, nombre, email, password);
        }
    }

    // Integer y setObject: asi el test puede mandar un stock NULL
    private static void insertarIngrediente(String nombre, Integer stock) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERTAR_INGREDIENTE)) {
            ps.setString(1, nombre);
            ps.setObject(2, stock);
            ps.executeUpdate();
        }
    }

    private static int contarClientes() throws SQLException {
        return contarFilas(CONTAR_CLIENTES);
    }

    private static int contarIngredientes() throws SQLException {
        return contarFilas(CONTAR_INGREDIENTES);
    }

    private static void ejecutarSql(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            ps.executeUpdate();
        }
    }

    // La Margarita (id 1) es una pizza mediana a 8.50 con tomate (id 1)
    private static void insertarPizzaDeEjemplo() throws SQLException {
        insertarIngrediente("Tomate", 100);
        ejecutarSql("INSERT INTO producto (nombre) VALUES ('Margarita')");
        ejecutarSql("INSERT INTO pizza (id) VALUES (1)");
        ejecutarSql("INSERT INTO configuracion (producto_id, size, precio) VALUES (1, 'MEDIANA', 8.50)");
        ejecutarSql("INSERT INTO producto_ingrediente (producto_id, ingrediente_id) VALUES (1, 1)");
    }

    // Ana (id 1) tiene un pedido (id 1) con 2 margaritas medianas. Sin estado ni total: los pone MySQL por defecto
    private static void insertarPedidoDeEjemplo() throws SQLException {
        insertarPizzaDeEjemplo();
        insertarCliente("11111111A", "Ana García", "ana@test.com", "password123");
        ejecutarSql("INSERT INTO pedido (fecha, cliente_id) VALUES (NOW(), 1)");
        ejecutarSql("INSERT INTO linea_pedido (pedido_id, producto_id, cantidad, size, precio_unitario) "
                + "VALUES (1, 1, 2, 'MEDIANA', 8.50)");
    }

    private static int contarFilas(String sql) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Nested
    @DisplayName("DatabaseConf")
    class Conexion {

        @Test
        @DisplayName("getConnection() se conecta al esquema pizzeria-jdbc")
        void seConectaAlEsquema() throws SQLException {
            try (Connection conn = DatabaseConf.getConnection()) {
                assertEquals("pizzeria-jdbc", conn.getCatalog());
            }
        }

        @Test
        @DisplayName("enTransaccion() guarda todas las sentencias si ninguna falla (commit)")
        void guardaTodoSiNadaFalla() throws SQLException {
            DatabaseConf.enTransaccion(conn -> {
                insertarCliente(conn, "11111111A", "Ana García", "ana@test.com", "password123");
                insertarCliente(conn, "22222222B", "Carlos Ruiz", "carlos@test.com", "password456");
            });

            assertEquals(2, contarClientes());
        }

        @Test
        @DisplayName("enTransaccion() deshace también lo anterior si falla una sentencia SQL (rollback) y relanza la excepción")
        void deshaceTodoSiFallaUnaSentencia() throws SQLException {
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> DatabaseConf.enTransaccion(conn -> {
                insertarCliente(conn, "11111111A", "Ana García", "ana@test.com", "password123");
                // Email repetido: lo rechaza el UNIQUE de la tabla
                insertarCliente(conn, "22222222B", "Carlos Ruiz", "ana@test.com", "password456");
            }));

            assertEquals(0, contarClientes());
        }

        @Test
        @DisplayName("enTransaccion() también deshace todo si falla el código Java a mitad (RuntimeException)")
        void deshaceTodoSiFallaElCodigoJava() throws SQLException {
            assertThrows(IllegalStateException.class, () -> DatabaseConf.enTransaccion(conn -> {
                insertarCliente(conn, "11111111A", "Ana García", "ana@test.com", "password123");
                throw new IllegalStateException("Fallo a mitad de la transacción");
            }));

            assertEquals(0, contarClientes());
        }
    }

    @Nested
    @DisplayName("EsquemaBaseDatos")
    class Esquema {

        @Test
        @DisplayName("borrarYCrearTablas() deja la tabla cliente creada y vacía")
        void borrarYCrearTablasDejaLaTablaVacia() throws SQLException {
            insertarCliente("11111111A", "Ana García", "ana@test.com", "password123");

            EsquemaBaseDatos.borrarYCrearTablas();

            assertEquals(0, contarClientes());
        }

        @Test
        @DisplayName("crearTablas() no borra los datos que ya hay")
        void crearTablasConservaLosDatos() throws SQLException {
            insertarCliente("11111111A", "Ana García", "ana@test.com", "password123");

            EsquemaBaseDatos.crearTablas();

            assertEquals(1, contarClientes());
        }

        @Test
        @DisplayName("la dirección y el teléfono son opcionales: un cliente sin ellos se guarda")
        void direccionYTelefonoSonOpcionales() throws SQLException {
            insertarCliente("11111111A", "Ana García", "ana@test.com", "password123");

            assertEquals(1, contarClientes());
        }

        @Test
        @DisplayName("el DNI, el nombre, el email y la contraseña son obligatorios")
        void restoDeCamposObligatorios() throws SQLException {
            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente(null, "Ana García", "ana@test.com", "password123"));
            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente("11111111A", null, "ana@test.com", "password123"));
            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente("11111111A", "Ana García", null, "password123"));
            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente("11111111A", "Ana García", "ana@test.com", null));
            assertEquals(0, contarClientes());
        }

        @Test
        @DisplayName("no admite dos clientes con el mismo DNI ni con el mismo email")
        void dniYEmailNoSeRepiten() throws SQLException {
            insertarCliente("11111111A", "Ana García", "ana@test.com", "password123");

            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente("11111111A", "Carlos Ruiz", "carlos@test.com", "password456"));
            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> insertarCliente("22222222B", "Carlos Ruiz", "ana@test.com", "password456"));
            assertEquals(1, contarClientes());
        }

        @Test
        @DisplayName("borrarYCrearTablas() también deja la tabla ingrediente creada y vacía")
        void borrarYCrearTablasVaciaLosIngredientes() throws SQLException {
            insertarIngrediente("Tomate", 100);

            EsquemaBaseDatos.borrarYCrearTablas();

            assertEquals(0, contarIngredientes());
        }

        @Test
        @DisplayName("el nombre y el stock del ingrediente son obligatorios")
        void nombreYStockDelIngredienteObligatorios() throws SQLException {
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> insertarIngrediente(null, 100));
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> insertarIngrediente("Tomate", null));
            assertEquals(0, contarIngredientes());
        }

        @Test
        @DisplayName("no admite dos ingredientes con el mismo nombre, aunque cambien las mayúsculas")
        void nombreDelIngredienteNoSeRepite() throws SQLException {
            insertarIngrediente("Tomate", 100);

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> insertarIngrediente("TOMATE", 20));
            assertEquals(1, contarIngredientes());
        }

        @Test
        @DisplayName("el stock no puede ser negativo: lo impide el CHECK de la tabla")
        void stockNoPuedeSerNegativo() throws SQLException {
            // MySQL no usa una subclase concreta para el CHECK: se comprueba el mensaje
            SQLException error = assertThrows(SQLException.class, () -> insertarIngrediente("Tomate", -1));
            assertTrue(error.getMessage().startsWith("Check constraint"));
            assertEquals(0, contarIngredientes());
        }
    }

    @Nested
    @DisplayName("Tablas de productos (herencia Joined)")
    class TablasDeProductos {

        @Test
        @DisplayName("borrar un producto borra en cascada su fila de pizza, sus tamaños y sus ingredientes, pero no el ingrediente")
        void borrarProductoBorraEnCascada() throws SQLException {
            insertarPizzaDeEjemplo();

            ejecutarSql("DELETE FROM producto WHERE id = 1");

            assertEquals(0, contarFilas("SELECT COUNT(*) FROM pizza"));
            assertEquals(0, contarFilas("SELECT COUNT(*) FROM configuracion"));
            assertEquals(0, contarFilas("SELECT COUNT(*) FROM producto_ingrediente"));
            assertEquals(1, contarIngredientes());
        }

        @Test
        @DisplayName("no se puede borrar un ingrediente que usa un producto (ON DELETE RESTRICT)")
        void ingredienteEnUsoNoSeBorra() throws SQLException {
            insertarPizzaDeEjemplo();

            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> ejecutarSql("DELETE FROM ingrediente WHERE id = 1"));
            assertEquals(1, contarIngredientes());
        }

        @Test
        @DisplayName("un producto no puede repetir tamaño ni ingrediente")
        void productoNoRepiteTamanyoNiIngrediente() throws SQLException {
            insertarPizzaDeEjemplo();

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> ejecutarSql(
                    "INSERT INTO configuracion (producto_id, size, precio) VALUES (1, 'MEDIANA', 9.00)"));
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> ejecutarSql(
                    "INSERT INTO producto_ingrediente (producto_id, ingrediente_id) VALUES (1, 1)"));
        }

        @Test
        @DisplayName("una subtabla no admite un id que no esté en producto, y vegano es false si no se indica")
        void subtablaNecesitaProductoYVeganoPorDefecto() throws SQLException {
            insertarPizzaDeEjemplo();

            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> ejecutarSql("INSERT INTO pasta (id, precio) VALUES (99, 9.00)"));
            assertEquals(1, contarFilas("SELECT COUNT(*) FROM pizza WHERE vegano = FALSE"));
        }
    }

    @Nested
    @DisplayName("Tablas de pedidos")
    class TablasDePedidos {

        @Test
        @DisplayName("si no se indican, el estado es PENDIENTE y el total 0 (DEFAULT)")
        void estadoPendientePorDefecto() throws SQLException {
            insertarPedidoDeEjemplo();

            assertEquals(1, contarFilas("SELECT COUNT(*) FROM pedido WHERE estado = 'PENDIENTE' AND precio_total = 0"));
        }

        @Test
        @DisplayName("borrar un pedido borra sus líneas en cascada")
        void borrarPedidoBorraSusLineas() throws SQLException {
            insertarPedidoDeEjemplo();

            ejecutarSql("DELETE FROM pedido WHERE id = 1");

            assertEquals(0, contarFilas("SELECT COUNT(*) FROM linea_pedido"));
        }

        @Test
        @DisplayName("no se puede borrar un cliente con pedidos ni un producto que ya se ha pedido (ON DELETE RESTRICT)")
        void clienteYProductoPedidosNoSeBorran() throws SQLException {
            insertarPedidoDeEjemplo();

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> ejecutarSql("DELETE FROM cliente WHERE id = 1"));
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> ejecutarSql("DELETE FROM producto WHERE id = 1"));
            assertEquals(1, contarClientes());
            assertEquals(1, contarFilas("SELECT COUNT(*) FROM producto"));
        }

        @Test
        @DisplayName("una línea necesita una cantidad mayor que 0 y el estado tiene que ser uno de los cuatro")
        void cantidadYEstadoValidos() throws SQLException {
            insertarPedidoDeEjemplo();

            SQLException errorCantidad = assertThrows(SQLException.class, () -> ejecutarSql(
                    "INSERT INTO linea_pedido (pedido_id, producto_id, cantidad, precio_unitario) VALUES (1, 1, 0, 8.50)"));
            assertThrows(SQLException.class, () -> ejecutarSql("UPDATE pedido SET estado = 'PERDIDO' WHERE id = 1"));

            assertTrue(errorCantidad.getMessage().startsWith("Check constraint"));
            assertEquals(1, contarFilas("SELECT COUNT(*) FROM linea_pedido"));
            assertEquals(1, contarFilas("SELECT COUNT(*) FROM pedido WHERE estado = 'PENDIENTE'"));
        }

        @Test
        @DisplayName("el método de pago es opcional (NULL si no se indica) y solo admite TARJETA o EFECTIVO")
        void metodoDePagoOpcionalYConValoresFijos() throws SQLException {
            insertarPedidoDeEjemplo();
            assertEquals(1, contarFilas("SELECT COUNT(*) FROM pedido WHERE metodo_pago IS NULL"));

            ejecutarSql("UPDATE pedido SET metodo_pago = 'EFECTIVO' WHERE id = 1");
            assertThrows(SQLException.class, () -> ejecutarSql("UPDATE pedido SET metodo_pago = 'BIZUM' WHERE id = 1"));

            assertEquals(1, contarFilas("SELECT COUNT(*) FROM pedido WHERE metodo_pago = 'EFECTIVO'"));
        }
    }
}
