package org.pizzeria.controller;

import org.pizzeria.controller.dao.ProductoDao;
import org.pizzeria.controller.dao.impl.JdbcProductoDao;
import org.pizzeria.exception.ProductoEnUsoException;
import org.pizzeria.exception.ProductoNoEncontradoException;
import org.pizzeria.exception.ProductoYaExisteException;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Producto;
import org.pizzeria.utils.IngredienteCsvUtils;
import org.pizzeria.utils.ProductoJsonUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

/**
 * Casos de uso del catálogo de productos (pizzas, pastas y bebidas).
 * <p>
 * Flujo: valida las reglas (nombre único, no cambiar el tipo, no borrar un producto ya pedido)
 * y delega en {@link ProductoDao}. También importa y exporta productos (JSON) e ingredientes (CSV).
 */
public class ProductoController {
    private final ProductoDao productoDao = JdbcProductoDao.getInstance();

    /**
     * @return todo el catálogo, en una lista que no se puede modificar
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Producto> listarTodos() throws SQLException {
        return productoDao.findAll();
    }

    /**
     * Busca un producto por su id, con sus tamaños e ingredientes.
     *
     * @param id id del producto
     * @return el producto encontrado (Pizza, Pasta o Bebida)
     * @throws ProductoNoEncontradoException si no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Producto buscarPorId(long id) throws ProductoNoEncontradoException, SQLException {
        return productoDao.findById(id)
                .orElseThrow(() -> new ProductoNoEncontradoException("No existe ningún producto con id " + id));
    }

    /**
     * Devuelve los ingredientes de un producto, leídos en una sola consulta (JOIN).
     * La bebida no tiene ingredientes y devuelve una lista vacía.
     *
     * @param productoId id del producto
     * @return sus ingredientes, en el orden en que se guardaron
     * @throws ProductoNoEncontradoException si el producto no existe
     * @throws SQLException si falla el acceso a la base de datos
     */
    public List<Ingrediente> listarIngredientes(long productoId) throws ProductoNoEncontradoException, SQLException {
        buscarPorId(productoId);
        return productoDao.findIngredientesByProducto(productoId);
    }

    /**
     * Añade un producto al catálogo. Sus ingredientes tienen que estar ya guardados: si no,
     * MySQL lo rechaza y no se guarda nada. Al guardarlo se le pone el id generado.
     *
     * @param producto producto nuevo, sin id
     * @return el mismo producto, ya con su id
     * @throws IllegalArgumentException  si el producto es {@code null} o no tiene nombre
     * @throws ProductoYaExisteException si ya existe un producto con ese nombre
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Producto agregarProducto(Producto producto) throws ProductoYaExisteException, SQLException {
        validarProducto(producto);
        if (productoDao.findByNombre(producto.getNombre()).isPresent()) {
            throw new ProductoYaExisteException("Ya existe un producto con el nombre: " + producto.getNombre());
        }
        // Al guardarlo, MySQL genera el id y save se lo pone a este mismo objeto
        productoDao.save(producto);
        return producto;
    }

    /**
     * Cambia todo menos el tipo: nombre, precio o tamaños, vegano e ingredientes.
     *
     * @param producto producto con su id y los datos nuevos
     * @return el mismo producto
     * @throws IllegalArgumentException      si faltan datos o se intenta cambiar el tipo (p. ej. de pizza a pasta)
     * @throws ProductoNoEncontradoException si no existe ningún producto con ese id
     * @throws ProductoYaExisteException     si el nombre nuevo ya lo tiene otro producto
     * @throws SQLException si falla el acceso a la base de datos
     */
    public Producto actualizarProducto(Producto producto)
            throws ProductoNoEncontradoException, ProductoYaExisteException, SQLException {
        validarProducto(producto);
        Producto existente = buscarPorId(producto.getId());
        if (existente.getClass() != producto.getClass()) {
            throw new IllegalArgumentException("El producto " + producto.getId() + " es " + existente.getTipo()
                    + " y no puede pasar a ser " + producto.getTipo());
        }
        if (nombreDeOtroProducto(producto)) {
            throw new ProductoYaExisteException("Ya existe otro producto con el nombre: " + producto.getNombre());
        }
        productoDao.update(producto);
        return producto;
    }

    /**
     * Borra un producto del catálogo. Un producto que ya se ha pedido no se borra
     * (en MySQL también lo impide el {@code ON DELETE RESTRICT}).
     *
     * @param id id del producto
     * @throws ProductoNoEncontradoException si no existe
     * @throws ProductoEnUsoException        si está en alguna línea de pedido
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void eliminarProducto(long id) throws ProductoNoEncontradoException, ProductoEnUsoException, SQLException {
        Producto producto = buscarPorId(id);
        if (productoDao.estaEnUso(id)) {
            throw new ProductoEnUsoException("El producto " + producto.getNombre()
                    + " ya se ha pedido y no se puede borrar");
        }
        productoDao.delete(id);
    }

    /**
     * Lee los ingredientes del fichero por defecto {@code ingredientes.csv}.
     *
     * @return los ingredientes leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es un CSV válido
     */
    public List<Ingrediente> importarIngredientes() throws IOException {
        return IngredienteCsvUtils.importarIngredientes();
    }

    /**
     * Lee los ingredientes de un fichero CSV.
     *
     * @param ruta fichero a leer
     * @return los ingredientes leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es un CSV válido
     */
    public List<Ingrediente> importarIngredientes(Path ruta) throws IOException {
        return IngredienteCsvUtils.importarIngredientes(ruta);
    }

    /**
     * Escribe los ingredientes en el fichero por defecto {@code ingredientes.csv}.
     *
     * @param ingredientes ingredientes a exportar
     * @throws IOException si no se puede escribir el fichero
     */
    public void exportarIngredientes(List<Ingrediente> ingredientes) throws IOException {
        IngredienteCsvUtils.exportarIngredientes(ingredientes);
    }

    /**
     * Escribe los ingredientes en un fichero CSV.
     *
     * @param ingredientes ingredientes a exportar
     * @param ruta         fichero de destino
     * @throws IOException si no se puede escribir el fichero
     */
    public void exportarIngredientes(List<Ingrediente> ingredientes, Path ruta) throws IOException {
        IngredienteCsvUtils.exportarIngredientes(ingredientes, ruta);
    }

    /**
     * Lee los productos del fichero por defecto {@code productos.json}.
     *
     * @return los productos leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es un JSON válido
     */
    public List<Producto> importarProductos() throws IOException {
        return ProductoJsonUtils.importarProductos();
    }

    /**
     * Lee los productos de un fichero JSON.
     *
     * @param ruta fichero a leer
     * @return los productos leídos (sin guardar en la base de datos)
     * @throws IOException si no se puede leer el fichero o no es un JSON válido
     */
    public List<Producto> importarProductos(Path ruta) throws IOException {
        return ProductoJsonUtils.importarProductos(ruta);
    }

    /**
     * Exporta el catálogo completo al fichero por defecto {@code productos.json}.
     *
     * @throws IOException  si no se puede escribir el fichero
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void exportarProductos() throws IOException, SQLException {
        ProductoJsonUtils.exportarProductos(listarTodos());
    }

    /**
     * Exporta el catálogo completo a un fichero JSON.
     *
     * @param ruta fichero de destino
     * @throws IOException  si no se puede escribir el fichero
     * @throws SQLException si falla el acceso a la base de datos
     */
    public void exportarProductos(Path ruta) throws IOException, SQLException {
        ProductoJsonUtils.exportarProductos(listarTodos(), ruta);
    }

    /**
     * Comprueba si el nombre lo tiene otro producto. Su propio nombre no cuenta.
     *
     * @param producto producto que se quiere actualizar
     * @return {@code true} si otro producto ya usa ese nombre
     * @throws SQLException si falla el acceso a la base de datos
     */
    private boolean nombreDeOtroProducto(Producto producto) throws SQLException {
        return productoDao.findByNombre(producto.getNombre())
                .filter(otro -> otro.getId() != producto.getId())
                .isPresent();
    }

    /**
     * Comprueba que el producto no sea {@code null} y tenga nombre.
     *
     * @param producto producto a comprobar
     * @throws IllegalArgumentException si algún dato no es válido
     */
    private static void validarProducto(Producto producto) {
        if (producto == null) {
            throw new IllegalArgumentException("El producto no puede ser null");
        }
        if (producto.getNombre() == null || producto.getNombre().isBlank()) {
            throw new IllegalArgumentException("El nombre es un dato obligatorio");
        }
    }

}
