package org.pizzeria.controller.dao;

import org.pizzeria.model.Cliente;

import java.sql.SQLException;
import java.util.Optional;

/**
 * DAO de clientes: el CRUD de {@link Dao} más las búsquedas propias del cliente.
 */
public interface ClienteDao extends Dao<Cliente> {

    /**
     * Busca un cliente por email (sin distinguir mayúsculas).
     *
     * @param email email a buscar
     * @return el cliente, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<Cliente> findByEmail(String email) throws SQLException;

    /**
     * Busca un cliente por DNI (sin distinguir mayúsculas en la letra).
     *
     * @param dni DNI a buscar
     * @return el cliente, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<Cliente> findByDni(String dni) throws SQLException;

    /**
     * @param id id del cliente
     * @return {@code true} si el cliente tiene algún pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    boolean tienePedidos(long id) throws SQLException;
}
