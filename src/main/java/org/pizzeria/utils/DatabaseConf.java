package org.pizzeria.utils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Configuración de la conexión a MySQL y ayuda para las transacciones.
 * <p>
 * El enunciado fija el esquema {@code pizzeria-jdbc} de MySQL en {@code localhost:3306}.
 */
public final class DatabaseConf {

    // El enunciado fija el esquema "pizzeria-jdbc" de MySQL en el puerto 3306
    private static final String URL = "jdbc:mysql://localhost:3306/pizzeria-jdbc";
    private static final String USER = "root";
    private static final String PASS = "root";

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private DatabaseConf() {
    }

    /**
     * Abre una conexión nueva. Cada operación pide su propia conexión y la cierra al terminar
     * (try-with-resources).
     *
     * @return una conexión abierta a la base de datos
     * @throws SQLException si no se puede conectar
     */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    /**
     * Lo que se ejecuta dentro de una transacción. {@code Consumer<Connection>} no sirve:
     * no puede lanzar {@code SQLException}.
     */
    @FunctionalInterface
    public interface OperacionJdbc {
        /**
         * @param conn conexión de la transacción (sin autocommit)
         * @throws SQLException si falla el acceso a la base de datos
         */
        void ejecutar(Connection conn) throws SQLException;
    }

    /**
     * Ejecuta la operación en una transacción, todo o nada: {@code commit} si todas las sentencias van
     * bien y {@code rollback} si falla cualquiera. Así nunca queda guardada solo una parte (por ejemplo,
     * un pedido sin sus líneas).
     *
     * @param operacion sentencias a ejecutar con la misma conexión
     * @throws SQLException si falla alguna sentencia (después de deshacer los cambios)
     */
    public static void enTransaccion(OperacionJdbc operacion) throws SQLException {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                operacion.ejecutar(conn);
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        }
    }
}
