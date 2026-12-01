package org.pizzeria.controller.dao.impl;

import org.pizzeria.controller.dao.IngredienteDao;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.utils.DatabaseConf;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.pizzeria.controller.dao.impl.JdbcUtils.consultar;
import static org.pizzeria.controller.dao.impl.JdbcUtils.ejecutar;
import static org.pizzeria.controller.dao.impl.JdbcUtils.existe;
import static org.pizzeria.controller.dao.impl.JdbcUtils.insertar;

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
            long id = insertar(conn, INSERT, ingrediente.getNombre(), ingrediente.getStock());
            // Lo ultimo: si el ingrediente ya tenia id, setId lanza IllegalStateException y el rollback deshace el INSERT
            ingrediente.setId(id);
        });
    }

    @Override
    public Optional<Ingrediente> findById(long id) throws SQLException {
        return buscarUno(SELECT_BY_ID, id);
    }

    @Override
    public List<Ingrediente> findAll() throws SQLException {
        return consultar(SELECT_ALL, JdbcIngredienteDao::mapear);
    }

    // El tercer "?" es el del WHERE: solo cambia la fila de este ingrediente
    @Override
    public void update(Ingrediente ingrediente) throws SQLException {
        ejecutar(UPDATE, ingrediente.getNombre(), ingrediente.getStock(), ingrediente.getId());
    }

    @Override
    public void delete(long id) throws SQLException {
        ejecutar(DELETE, id);
    }

    @Override
    public Optional<Ingrediente> findByNombre(String nombre) throws SQLException {
        return buscarUno(SELECT_BY_NOMBRE, nombre);
    }

    @Override
    public boolean estaEnUso(long id) throws SQLException {
        return existe(SELECT_EN_USO, id);
    }

    private static Optional<Ingrediente> buscarUno(String sql, Object parametro) throws SQLException {
        return consultar(sql, JdbcIngredienteDao::mapear, parametro).stream().findFirst();
    }

    private static Ingrediente mapear(ResultSet rs) throws SQLException {
        return new Ingrediente(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getInt("stock"));
    }
}
