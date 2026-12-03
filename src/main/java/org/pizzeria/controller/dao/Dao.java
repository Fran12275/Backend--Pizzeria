package org.pizzeria.controller.dao;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Operaciones CRUD comunes a todos los DAO (Data Access Object).
 * Las propias de cada entidad van en su interfaz ({@link ClienteDao}, {@link ProductoDao}...).
 * <p>
 * Los controladores solo conocen estas interfaces; las implementaciones JDBC están en el paquete {@code impl}.
 *
 * @param <T> tipo de entidad que guarda el DAO
 */
public interface Dao<T> {

    /**
     * Guarda un objeto nuevo y le pone el id que genera la base de datos.
     *
     * @param entidad objeto sin id
     * @throws IllegalStateException si el objeto ya tenía id (no se guarda nada)
     * @throws SQLException si falla el acceso a la base de datos
     */
    void save(T entidad) throws SQLException;

    /**
     * Busca por id. Devuelve un {@code Optional} vacío si no existe: quien llama decide qué hacer,
     * sin riesgo de {@code NullPointerException}.
     *
     * @param id id a buscar
     * @return el objeto, o vacío si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    Optional<T> findById(long id) throws SQLException;

    /**
     * @return todos los objetos guardados, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    List<T> findAll() throws SQLException;

    /**
     * Guarda los datos actuales del objeto en la fila que tiene su id.
     *
     * @param entidad objeto con su id y los datos nuevos
     * @throws SQLException si falla el acceso a la base de datos
     */
    void update(T entidad) throws SQLException;

    /**
     * Borra la fila con ese id. Basta con el id: no hace falta tener el objeto entero.
     *
     * @param id id a borrar
     * @throws SQLException si falla el acceso a la base de datos
     */
    void delete(long id) throws SQLException;
}
