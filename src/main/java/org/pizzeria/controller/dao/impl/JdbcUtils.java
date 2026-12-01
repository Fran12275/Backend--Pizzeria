package org.pizzeria.controller.dao.impl;

import org.pizzeria.utils.DatabaseConf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

// Lo que repetian los cuatro DAO: ejecutar una sentencia, insertar leyendo el id generado, comprobar si hay
// alguna fila y leer una lista. Sin public: solo la usan los DAO de este paquete
final class JdbcUtils {

    // Convierte la fila actual del ResultSet en un objeto: cada DAO pasa el suyo (su metodo mapear)
    @FunctionalInterface
    interface MapeadorFila<T> {
        T mapear(ResultSet rs) throws SQLException;
    }

    private JdbcUtils() {
    }

    // Los datos siempre van como parametros "?", nunca pegados al SQL: asi se evita la inyeccion SQL.
    // Un parametro null guarda NULL en la columna
    static void asignarParametros(PreparedStatement ps, Object... parametros) throws SQLException {
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
    }

    // Una sola sentencia con su propia conexion: MySQL la hace entera o no la hace, no hace falta transaccion
    static void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection()) {
            ejecutar(conn, sql, parametros);
        }
    }

    // Una sentencia dentro de la conexion que se le pasa: la de una transaccion (enTransaccion)
    static void ejecutar(Connection conn, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            ps.executeUpdate();
        }
    }

    // INSERT que devuelve el id que ha generado MySQL (AUTO_INCREMENT)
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

    // true si la consulta devuelve alguna fila: para las comprobaciones "SELECT 1 ... LIMIT 1"
    static boolean existe(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            asignarParametros(ps, parametros);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Cada fila pasa por el mapeador del DAO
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
