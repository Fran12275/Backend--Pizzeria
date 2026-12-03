package org.pizzeria.utils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.pizzeria.model.product.Producto;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Importa y exporta productos en JSON con Jackson.
 * <p>
 * Cada producto lleva el campo {@code "tipo"} ({@code pizza}, {@code pasta} o {@code bebida}) para
 * saber qué clase crear al importar. El id no se exporta.
 */
public final class ProductoJsonUtils {
    public static final String FICHERO_PRODUCTOS = "productos.json";

    private static final TypeReference<List<Producto>> TIPO_LISTA_PRODUCTOS = new TypeReference<List<Producto>>() {};

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private ProductoJsonUtils() {
    }

    /**
     * Escribe los productos en el fichero por defecto {@value #FICHERO_PRODUCTOS}.
     *
     * @param productos productos a exportar
     * @throws IOException si no se puede escribir el fichero
     */
    public static void exportarProductos(List<Producto> productos) throws IOException {
        exportarProductos(productos, Path.of(FICHERO_PRODUCTOS));
    }

    /**
     * Escribe los productos en un fichero JSON con sangría.
     *
     * @param productos productos a exportar
     * @param ruta      fichero de destino (se sobrescribe)
     * @throws IOException si no se puede escribir el fichero
     * @throws NullPointerException si la lista o la ruta son {@code null}
     */
    public static void exportarProductos(List<Producto> productos,Path ruta) throws IOException {
        Objects.requireNonNull(productos, "La lista de productos no puede ser null");
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        MAPPER.writerFor(TIPO_LISTA_PRODUCTOS).writeValue(ruta.toFile(), productos);
    }

    /**
     * Lee los productos del fichero por defecto {@value #FICHERO_PRODUCTOS}.
     *
     * @return los productos leídos
     * @throws IOException si no se puede leer o no es válido
     */
    public static List<Producto> importarProductos() throws IOException {
        return importarProductos(Path.of(FICHERO_PRODUCTOS));
    }

    /**
     * Lee los productos de un fichero JSON. Los constructores de cada producto validan sus datos.
     *
     * @param ruta fichero a leer
     * @return los productos leídos (lista vacía si el JSON es {@code null})
     * @throws IOException si no se puede leer, no es un JSON válido o contiene un producto {@code null}
     * @throws NullPointerException si la ruta es {@code null}
     */
    public static List<Producto> importarProductos(Path ruta) throws IOException {
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        List<Producto> productos = MAPPER.readValue(ruta.toFile(), TIPO_LISTA_PRODUCTOS);
        if (productos == null) {
            return List.of();
        }
        comprobarSinNulos(productos, ruta);
        return productos;
    }

    /**
     * Un {@code null} en la lista solo puede venir de un JSON escrito a mano: se rechaza el fichero entero.
     *
     * @param productos productos leídos
     * @param ruta      fichero, para el mensaje de error
     * @throws IOException si algún producto es {@code null}
     */
    private static void comprobarSinNulos(List<Producto> productos, Path ruta) throws IOException {
        int posicion = productos.indexOf(null);
        if (posicion != -1) {
            throw new IOException("El fichero " + ruta + " contiene un producto null en la posicion " + (posicion + 1));
        }
    }
}
