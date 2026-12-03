package org.pizzeria.controller;

import org.pizzeria.controller.dao.ClienteDao;
import org.pizzeria.controller.dao.impl.JdbcClienteDao;
import org.pizzeria.exception.ClienteConPedidosException;
import org.pizzeria.exception.ClienteNoEncontradoException;
import org.pizzeria.exception.ClienteYaExisteException;
import org.pizzeria.exception.CredencialesInvalidasException;
import org.pizzeria.model.Cliente;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Casos de uso de los clientes: registro, login, búsquedas, actualización y borrado.
 * <p>
 * Flujo: valida los datos y las reglas de negocio (email y DNI únicos, no borrar clientes con
 * pedidos) y después delega en {@link ClienteDao} para leer o escribir en MySQL.
 */
public class ClienteController {
    private final ClienteDao clienteDao = JdbcClienteDao.getInstance();

    /**
     * Registra un cliente nuevo. Al guardarlo, MySQL genera el id y se le pone a este mismo objeto.
     *
     * @param clienteSinId cliente con sus datos y sin id
     * @return el mismo cliente, ya con su id
     * @throws IllegalArgumentException si falta algún dato obligatorio
     * @throws ClienteYaExisteException si ya hay un cliente con ese email o ese DNI
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Cliente registrar(Cliente clienteSinId) throws ClienteYaExisteException, SQLException {
        validarDatosCliente(clienteSinId);

        if (buscarPorEmail(clienteSinId.getEmail()).isPresent()){
            throw new ClienteYaExisteException("Ya existe un cliente registrado con el email: " +
                    clienteSinId.getEmail());
        }
        if (dniEnUso(clienteSinId.getDni())){
            throw new ClienteYaExisteException("Ya existe un cliente registrado con el DNI: " +
                    clienteSinId.getDni());
        }
        // Al guardarlo, MySQL genera el id y save se lo pone a este mismo objeto
        clienteDao.save(clienteSinId);
        return clienteSinId;

    }
    /**
     * Inicia sesión con email y contraseña. Da el mismo mensaje tanto si falla el email como la
     * contraseña: así no se revela qué emails están registrados.
     *
     * @param email    email del cliente (sin distinguir mayúsculas)
     * @param password contraseña
     * @return el cliente que ha iniciado sesión
     * @throws CredencialesInvalidasException si el email no existe o la contraseña no coincide
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Cliente login(String email, String password) throws CredencialesInvalidasException, SQLException {
        // El mismo mensaje tanto si falla el email como la password: asi no se revela que emails estan registrados
        return buscarPorEmail(email)
                .filter(c -> c.getPassword().equals(password))
                .orElseThrow(() -> new CredencialesInvalidasException("El email o la contraseña no son correctos"));
    }

    /**
     * Busca un cliente por su id.
     *
     * @param id id del cliente
     * @return el cliente encontrado
     * @throws ClienteNoEncontradoException si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Cliente buscarPorId(long id) throws ClienteNoEncontradoException, SQLException {
        return clienteDao.findById(id)
                .orElseThrow(() -> new ClienteNoEncontradoException("No existe ningún cliente con id " + id));
    }

    /**
     * Busca un cliente por su email (sin distinguir mayúsculas).
     *
     * @param email email a buscar
     * @return el cliente, o vacío si no hay ninguno con ese email
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Optional<Cliente> buscarPorEmail(String email) throws SQLException {
        return clienteDao.findByEmail(email);
    }
    /**
     * @return todos los clientes, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Cliente> listarTodos() throws SQLException { return clienteDao.findAll();}

    /**
     * Guarda los datos nuevos de un cliente que ya existe.
     *
     * @param cliente cliente con su id y los datos nuevos
     * @throws IllegalArgumentException     si falta algún dato obligatorio
     * @throws ClienteNoEncontradoException si no existe ningún cliente con ese id
     * @throws SQLException si falla el acceso a la base de datos (por ejemplo, si el email o el DNI ya los usa otro cliente)
     */
    public void actualizar(Cliente cliente) throws ClienteNoEncontradoException, SQLException {
        validarDatosCliente(cliente);
        // Solo se actualiza un cliente que ya existe: si no, ClienteNoEncontradoException
        buscarPorId(cliente.getId());
        clienteDao.update(cliente);
    }

    /**
     * Borra un cliente. Un cliente con pedidos no se borra: son el historial
     * (en MySQL también lo impide el {@code ON DELETE RESTRICT}).
     *
     * @param id id del cliente
     * @throws ClienteNoEncontradoException si no existe
     * @throws ClienteConPedidosException   si tiene algún pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void eliminar(long id) throws ClienteNoEncontradoException, ClienteConPedidosException, SQLException {
        Cliente cliente = buscarPorId(id);
        if (clienteDao.tienePedidos(id)) {
            throw new ClienteConPedidosException("El cliente " + cliente.getEmail()
                    + " tiene pedidos y no se puede borrar");
        }
        clienteDao.delete(id);
    }

    /**
     * Comprueba si algún cliente ya tiene ese DNI. La letra puede venir en mayúscula o minúscula:
     * MySQL no las distingue, así que 12345678a es el mismo DNI que 12345678A.
     *
     * @param dni DNI a comprobar
     * @return {@code true} si ya está registrado
     * @throws SQLException si falla el acceso a la base de datos
     */
    private boolean dniEnUso(String dni) throws SQLException {
        return clienteDao.findByDni(dni).isPresent();
    }

    /**
     * Comprueba que el cliente no sea {@code null} y tenga email, nombre, DNI y contraseña.
     *
     * @param cliente cliente a comprobar
     * @throws IllegalArgumentException si falta algún dato obligatorio
     */
    private void validarDatosCliente(Cliente cliente){
        if (cliente == null){
            throw new IllegalArgumentException("El cliente no puede ser null");
        }
        validarObligatorio(cliente.getEmail(), "El email");
        validarObligatorio(cliente.getNombre(), "El nombre");
        validarObligatorio(cliente.getDni(), "El DNI");
        validarObligatorio(cliente.getPassword(), "La contraseña");
    }

    /**
     * Un dato obligatorio no puede faltar ni estar en blanco (solo espacios tampoco vale).
     *
     * @param valor valor a comprobar
     * @param dato  nombre del dato, para el mensaje de error
     * @throws IllegalArgumentException si es {@code null} o está en blanco
     */
    private static void validarObligatorio(String valor, String dato) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException(dato + " es un dato obligatorio");
        }
    }
}
