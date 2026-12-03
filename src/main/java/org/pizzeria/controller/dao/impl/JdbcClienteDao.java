package org.pizzeria.controller.dao.impl;

import org.pizzeria.controller.dao.ClienteDao;
import org.pizzeria.model.Cliente;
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
 * Implementación JDBC de {@link ClienteDao} sobre la tabla {@code cliente}.
 * <p>
 * Es un singleton: la única instancia se crea al cargar la clase, así no hay problemas con varios hilos.
 * Los datos siempre van como parámetros {@code ?} del {@code PreparedStatement}, nunca pegados al SQL.
 */
public final class JdbcClienteDao implements ClienteDao {

    // Singleton: la unica instancia se crea al cargar la clase, asi no hay problemas con varios hilos
    private static final JdbcClienteDao INSTANCIA = new JdbcClienteDao();

    // Los datos siempre van como parametros "?" del PreparedStatement, nunca pegados al SQL: asi se evita la inyeccion SQL
    private static final String INSERT =
            "INSERT INTO cliente (dni, nombre, direccion, telefono, email, password) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE cliente SET dni = ?, nombre = ?, direccion = ?, telefono = ?, email = ?, password = ? WHERE id = ?";
    private static final String DELETE = "DELETE FROM cliente WHERE id = ?";
    private static final String SELECT_ALL = "SELECT id, dni, nombre, direccion, telefono, email, password FROM cliente";
    private static final String SELECT_BY_ID = SELECT_ALL + " WHERE id = ?";
    // MySQL compara los textos sin distinguir mayusculas (utf8mb4_0900_ai_ci): ANA@TEST.COM encuentra a ana@test.com
    private static final String SELECT_BY_EMAIL = SELECT_ALL + " WHERE email = ?";
    private static final String SELECT_BY_DNI = SELECT_ALL + " WHERE dni = ?";
    // Basta con encontrar un pedido: LIMIT 1 para no seguir buscando
    private static final String SELECT_CON_PEDIDOS = "SELECT 1 FROM pedido WHERE cliente_id = ? LIMIT 1";

    /**
     * Constructor privado: se usa la instancia única de {@link #getInstance()}.
     */
    private JdbcClienteDao() {
    }

    /**
     * @return la única instancia del DAO (singleton)
     */
    public static JdbcClienteDao getInstance() {
        return INSTANCIA;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Dirección y teléfono pueden ser {@code null}: se guardan como NULL. El id se pone lo último:
     * si el cliente ya tenía id, {@code setId} lanza la excepción y el rollback deshace el INSERT.
     */
    @Override
    public void save(Cliente cliente) throws SQLException {
        DatabaseConf.enTransaccion(conn -> {
            long id = insertar(conn, INSERT, cliente.getDni(), cliente.getNombre(), cliente.getDireccion(),
                    cliente.getTelefono(), cliente.getEmail(), cliente.getPassword());
            // Lo ultimo: si el cliente ya tenia id, setId lanza IllegalStateException y el rollback deshace el INSERT
            cliente.setId(id);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Cliente> findById(long id) throws SQLException {
        return buscarUno(SELECT_BY_ID, id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Cliente> findAll() throws SQLException {
        return consultar(SELECT_ALL, JdbcClienteDao::mapear);
    }

    /**
     * {@inheritDoc}
     * <p>
     * El último {@code ?} es el del WHERE: solo cambia la fila de este cliente.
     */
    @Override
    public void update(Cliente cliente) throws SQLException {
        ejecutar(UPDATE, cliente.getDni(), cliente.getNombre(), cliente.getDireccion(),
                cliente.getTelefono(), cliente.getEmail(), cliente.getPassword(), cliente.getId());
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
    public Optional<Cliente> findByEmail(String email) throws SQLException {
        return buscarUno(SELECT_BY_EMAIL, email);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Cliente> findByDni(String dni) throws SQLException {
        return buscarUno(SELECT_BY_DNI, dni);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean tienePedidos(long id) throws SQLException {
        return existe(SELECT_CON_PEDIDOS, id);
    }

    /**
     * Ejecuta una consulta que devuelve como mucho un cliente.
     *
     * @param sql       consulta con un {@code ?}
     * @param parametro valor del {@code ?}
     * @return el primer cliente encontrado, o vacío
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Optional<Cliente> buscarUno(String sql, Object parametro) throws SQLException {
        return consultar(sql, JdbcClienteDao::mapear, parametro).stream().findFirst();
    }

    /**
     * Crea un {@link Cliente} con la fila actual.
     *
     * @param rs resultado colocado en la fila
     * @return el cliente leído
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static Cliente mapear(ResultSet rs) throws SQLException {
        return new Cliente(
                rs.getLong("id"),
                rs.getString("dni"),
                rs.getString("nombre"),
                rs.getString("direccion"),
                rs.getString("telefono"),
                rs.getString("email"),
                rs.getString("password"));
    }
}
