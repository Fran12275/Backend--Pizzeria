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

public class ProductoController {
    private final ProductoDao productoDao = JdbcProductoDao.getInstance();

    public List<Producto> listarTodos() throws SQLException {
        return productoDao.findAll();
    }

    public Producto buscarPorId(long id) throws ProductoNoEncontradoException, SQLException {
        return productoDao.findById(id)
                .orElseThrow(() -> new ProductoNoEncontradoException("No existe ningún producto con id " + id));
    }

    // Una sola consulta (JOIN): la bebida no tiene ingredientes y devuelve una lista vacia
    public List<Ingrediente> listarIngredientes(long productoId) throws ProductoNoEncontradoException, SQLException {
        buscarPorId(productoId);
        return productoDao.findIngredientesByProducto(productoId);
    }

    // Sus ingredientes tienen que estar ya guardados: si no, MySQL lo rechaza y no se guarda nada
    public Producto agregarProducto(Producto producto) throws ProductoYaExisteException, SQLException {
        validarProducto(producto);
        if (productoDao.findByNombre(producto.getNombre()).isPresent()) {
            throw new ProductoYaExisteException("Ya existe un producto con el nombre: " + producto.getNombre());
        }
        // Al guardarlo, MySQL genera el id y save se lo pone a este mismo objeto
        productoDao.save(producto);
        return producto;
    }

    // Cambia todo menos el tipo: nombre, precio o tamanos, vegano e ingredientes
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

    // Un producto que ya se ha pedido no se borra (en MySQL tambien lo impide el ON DELETE RESTRICT)
    public void eliminarProducto(long id) throws ProductoNoEncontradoException, ProductoEnUsoException, SQLException {
        Producto producto = buscarPorId(id);
        if (productoDao.estaEnUso(id)) {
            throw new ProductoEnUsoException("El producto " + producto.getNombre()
                    + " ya se ha pedido y no se puede borrar");
        }
        productoDao.delete(id);
    }

    public List<Ingrediente> importarIngredientes() throws IOException {
        return IngredienteCsvUtils.importarIngredientes();
    }

    public List<Ingrediente> importarIngredientes(Path ruta) throws IOException {
        return IngredienteCsvUtils.importarIngredientes(ruta);
    }

    public void exportarIngredientes(List<Ingrediente> ingredientes) throws IOException {
        IngredienteCsvUtils.exportarIngredientes(ingredientes);
    }

    public void exportarIngredientes(List<Ingrediente> ingredientes, Path ruta) throws IOException {
        IngredienteCsvUtils.exportarIngredientes(ingredientes, ruta);
    }

    public List<Producto> importarProductos() throws IOException {
        return ProductoJsonUtils.importarProductos();
    }

    public List<Producto> importarProductos(Path ruta) throws IOException {
        return ProductoJsonUtils.importarProductos(ruta);
    }

    // Exporta el catalogo completo
    public void exportarProductos() throws IOException, SQLException {
        ProductoJsonUtils.exportarProductos(listarTodos());
    }

    public void exportarProductos(Path ruta) throws IOException, SQLException {
        ProductoJsonUtils.exportarProductos(listarTodos(), ruta);
    }

    // Su propio nombre no cuenta: solo choca si lo tiene otro producto
    private boolean nombreDeOtroProducto(Producto producto) throws SQLException {
        return productoDao.findByNombre(producto.getNombre())
                .filter(otro -> otro.getId() != producto.getId())
                .isPresent();
    }

    private static void validarProducto(Producto producto) {
        if (producto == null) {
            throw new IllegalArgumentException("El producto no puede ser null");
        }
        if (producto.getNombre() == null || producto.getNombre().isBlank()) {
            throw new IllegalArgumentException("El nombre es un dato obligatorio");
        }
    }

}
