package org.pizzeria.controller.dao.impl;

import org.pizzeria.controller.dao.IngredienteDao;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.utils.DatabaseConf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class JdbcIngredienteDao implements IngredienteDao {

    // Singleton: la unica instancia se crea al cargar la clase, asi no hay problemas con varios hilos
    private static final JdbcIngredienteDao INSTANCIA = new JdbcIngredienteDao();

    // Los datos siempre van como parametros "?" del PreparedStatement, nunca pegados al SQL: asi se evita la inyeccion SQL
    private static final String INSERT = "INSERT INTO ingrediente (nombre, stock) VALUES (?, ?)";
    private static final String UPDATE = "UPDATE ingrediente SET nombre = ?, stock = ? WHERE id = ?";
    private static final String DELETE = "DELETE FROM ingrediente WHERE id = ?";
    private static final String SELECT_ALL = "SELECT id, nombre, stock FROM ingrediente";
    private static final String SELECT_BY_ID = SELECT_ALL + " WHERE id = ?";
    // MySQL compara los textos sin distinguir mayusculas (utf8mb4_0900_ai_ci): TOMATE encuentra a Tomate
    private static final String SELECT_BY_NOMBRE = SELECT_ALL + " WHERE nombre = ?";
    // Basta con encontrar una fila: LIMIT 1 para no seguir buscando
    private static final String SELECT_EN_USO = "SELECT 1 FROM producto_ingrediente WHERE ingrediente_id = ? LIMIT 1";

    private JdbcIngredienteDao() {
    }

    public static JdbcIngredienteDao getInstance() {
        return INSTANCIA;
    }

    @Override
    public void save(Ingrediente ingrediente) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
                asignarDatos(ps, ingrediente);
                ps.executeUpdate();
                // Lo ultimo: si el ingrediente ya tenia id, setId lanza IllegalStateException y el rollback deshace el INSERT
                ingrediente.setId(leerIdGenerado(ps));
            }
        });
    }

    @Override
    public Optional<Ingrediente> findById(long id) throws SQLException {
        return buscarUno(SELECT_BY_ID, id);
    }

    @Override
    public List<Ingrediente> findAll() throws SQLException {
        return buscar(SELECT_ALL);
    }

    // Una sola sentencia: MySQL la hace entera o no la hace, asi que no hace falta transaccion
    @Override
    public void update(Ingrediente ingrediente) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE)) {
            asignarDatos(ps, ingrediente);
            // El tercer "?" es el del WHERE: solo cambia la fila de este ingrediente
            ps.setLong(3, ingrediente.getId());
            ps.executeUpdate();
        }
    }

    @Override
    public void delete(long id) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    @Override
    public Optional<Ingrediente> findByNombre(String nombre) throws SQLException {
        return buscarUno(SELECT_BY_NOMBRE, nombre);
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

    private static void asignarDatos(PreparedStatement ps, Ingrediente ingrediente) throws SQLException {
        ps.setString(1, ingrediente.getNombre());
        ps.setInt(2, ingrediente.getStock());
    }

    private static long leerIdGenerado(PreparedStatement ps) throws SQLException {
        try (ResultSet claves = ps.getGeneratedKeys()) {
            if (!claves.next()) {
                throw new SQLException("MySQL no ha devuelto el id del ingrediente guardado");
            }
            return claves.getLong(1);
        }
    }

    private static Optional<Ingrediente> buscarUno(String sql, Object parametro) throws SQLException {
        return buscar(sql, parametro).stream().findFirst();
    }

    private static List<Ingrediente> buscar(String sql, Object... parametros) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            return leerIngredientes(ps);
        }
    }

    private static List<Ingrediente> leerIngredientes(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<Ingrediente> ingredientes = new ArrayList<>();
            while (rs.next()) {
                ingredientes.add(mapear(rs));
            }
            // Copia que no se puede modificar: quien la recibe no puede cambiar la lista
            return List.copyOf(ingredientes);
        }
    }

    private static Ingrediente mapear(ResultSet rs) throws SQLException {
        return new Ingrediente(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getInt("stock"));
    }
}
