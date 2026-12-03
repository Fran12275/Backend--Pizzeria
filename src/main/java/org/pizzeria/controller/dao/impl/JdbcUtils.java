package org.pizzeria.controller.dao.impl;

import org.pizzeria.utils.DatabaseConf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Métodos JDBC que repetían los cuatro DAO: ejecutar una sentencia, insertar leyendo el id
 * generado, comprobar si hay alguna fila y leer una lista.
 * <p>
 * Sin {@code public}: solo la usan los DAO de este paquete.
 */
final class JdbcUtils {

    /**
     * Convierte la fila actual del {@code ResultSet} en un objeto: cada DAO pasa el suyo (su método {@code mapear}).
     *
     * @param <T> tipo del objeto que se crea con cada fila
     */
    @FunctionalInterface
    interface MapeadorFila<T> {
        /**
         * @param rs resultado colocado en la fila que hay que leer
         * @return el objeto creado con los datos de la fila
         * @throws SQLException si falla el acceso a la base de datos
         */
        T mapear(ResultSet rs) throws SQLException;
    }

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private JdbcUtils() {
    }

    /**
     * Rellena los {@code ?} de la sentencia en orden. Los datos siempre van como parámetros, nunca
     * pegados al SQL: así se evita la inyección SQL. Un parámetro {@code null} guarda NULL en la columna.
     *
     * @param ps         sentencia preparada
     * @param parametros valores de los {@code ?}, en orden
     * @throws SQLException si falla el acceso a la base de datos
     */
    static void asignarParametros(PreparedStatement ps, Object... parametros) throws SQLException {
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
    }

    /**
     * Ejecuta una sola sentencia (INSERT, UPDATE o DELETE) con su propia conexión. MySQL la hace
     * entera o no la hace: no hace falta transacción.
     *
     * @param sql        sentencia con {@code ?}
     * @param parametros valores de los {@code ?}
     * @throws SQLException si falla el acceso a la base de datos
     */
    static void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            ejecutar(conn, sql, parametros);
        }
    }

    /**
     * Ejecuta una sentencia dentro de la conexión que se le pasa: la de una transacción
     * ({@code DatabaseConf.enTransaccion}).
     *
     * @param conn       conexión de la transacción
     * @param sql        sentencia con {@code ?}
     * @param parametros valores de los {@code ?}
     * @throws SQLException si falla el acceso a la base de datos
     */
    static void ejecutar(Connection conn, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            ps.executeUpdate();
        }
    }

    /**
     * Ejecuta un INSERT y devuelve el id que ha generado MySQL ({@code AUTO_INCREMENT}).
     *
     * @param conn       conexión de la transacción
     * @param sql        INSERT con {@code ?}
     * @param parametros valores de los {@code ?}
     * @return el id generado
     * @throws SQLException si falla el INSERT o MySQL no devuelve el id
     */
    static long insertar(Connection conn, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            asignarParametros(ps, parametros);
            ps.executeUpdate();
            try (ResultSet claves = ps.getGeneratedKeys()) {
                if (!claves.next()) {
                    throw new SQLException("MySQL no ha devuelto el id generado");
                }
                return claves.getLong(1);
            }
        }
    }

    /**
     * Comprueba si la consulta devuelve alguna fila: para las comprobaciones {@code SELECT 1 ... LIMIT 1}.
     *
     * @param sql        consulta con {@code ?}
     * @param parametros valores de los {@code ?}
     * @return {@code true} si hay al menos una fila
     * @throws SQLException si falla el acceso a la base de datos
     */
    static boolean existe(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Ejecuta una consulta y convierte cada fila con el mapeador del DAO.
     *
     * @param sql        consulta con {@code ?}
     * @param mapeador   convierte una fila en un objeto
     * @param parametros valores de los {@code ?}
     * @param <T>        tipo de los objetos
     * @return los objetos leídos, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    static <T> List<T> consultar(String sql, MapeadorFila<T> mapeador, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> filas = new ArrayList<>();
                while (rs.next()) {
                    filas.add(mapeador.mapear(rs));
                }
                // Copia que no se puede modificar: quien la recibe no puede cambiar la lista
                return List.copyOf(filas);
            }
        }
    }
}
