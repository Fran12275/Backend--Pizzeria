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

/**
 * Implementación JDBC de {@link IngredienteDao} sobre la tabla {@code ingrediente}.
 * <p>
 * Es un singleton: la única instancia se crea al cargar la clase, así no hay problemas con varios hilos.
 * Los datos siempre van como parámetros {@code ?} del {@code PreparedStatement}, nunca pegados al SQL.
 */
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

    /**
     * Constructor privado: se usa la instancia única de {@link #getInstance()}.
     */
    private JdbcIngredienteDao() {
    }

    /**
     * @return la única instancia del DAO (singleton)
     */
    public static JdbcIngredienteDao getInstance() {
        return INSTANCIA;
    }

    /**
     * {@inheritDoc}
     * <p>
     * El id se pone lo último: si el ingrediente ya tenía id, {@code setId} lanza la excepción y el
     * rollback deshace el INSERT.
     */
    @Override
    public void save(Ingrediente ingrediente) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long id = insertar(conn, INSERT, ingrediente.getNombre(), ingrediente.getStock());
            // Lo ultimo: si el ingrediente ya tenia id, setId lanza IllegalStateException y el rollback deshace el INSERT
            ingrediente.setId(id);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Ingrediente> findById(long id) throws SQLException {
        return buscarUno(SELECT_BY_ID, id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Ingrediente> findAll() throws SQLException {
        return consultar(SELECT_ALL, JdbcIngredienteDao::mapear);
    }

    /**
     * {@inheritDoc}
     * <p>
     * El tercer {@code ?} es el del WHERE: solo cambia la fila de este ingrediente.
     */
    @Override
    public void update(Ingrediente ingrediente) throws SQLException {
        ejecutar(UPDATE, ingrediente.getNombre(), ingrediente.getStock(), ingrediente.getId());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(long id) throws SQLException {
        ejecutar(DELETE, id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Ingrediente> findByNombre(String nombre) throws SQLException {
        return buscarUno(SELECT_BY_NOMBRE, nombre);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean estaEnUso(long id) throws SQLException {
        return existe(SELECT_EN_USO, id);
    }

    /**
     * Ejecuta una consulta que devuelve como mucho un ingrediente.
     *
     * @param sql       consulta con un {@code ?}
     * @param parametro valor del {@code ?}
     * @return el primer ingrediente encontrado, o vacío
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Optional<Ingrediente> buscarUno(String sql, Object parametro) throws SQLException {
        return consultar(sql, JdbcIngredienteDao::mapear, parametro).stream().findFirst();
    }

    /**
     * Crea un {@link Ingrediente} con la fila actual.
     *
     * @param rs resultado colocado en la fila
     * @return el ingrediente leído
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Ingrediente mapear(ResultSet rs) throws SQLException {
        return new Ingrediente(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getInt("stock"));
    }
}
