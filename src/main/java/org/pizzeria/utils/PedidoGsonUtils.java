package org.pizzeria.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import org.pizzeria.model.pedido.Pedido;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Importa y exporta pedidos en JSON con Gson.
 * <p>
 * Las fechas se escriben como {@code yyyy-MM-dd HH:mm:ss}. El método de pago, el pedido de cada línea
 * y su producto son {@code transient}: no salen en el JSON. Al importar se comprueba cada pedido y se
 * vuelven a enlazar sus líneas.
 */
public final class PedidoGsonUtils {
    public static final String FICHERO_PEDIDOS = "pedidos.json";

    private static final Type TIPO_LISTA_PEDIDOS = new TypeToken<List<Pedido>>() {}.getType();

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .setDateFormat("yyyy-MM-dd HH:mm:ss")
            .create();

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private PedidoGsonUtils() {
    }

    /**
     * Escribe los pedidos en el fichero por defecto {@value #FICHERO_PEDIDOS}.
     *
     * @param pedidos pedidos a exportar
     * @throws IOException si no se puede escribir el fichero
     */
    public static void exportarPedidos(List<Pedido> pedidos) throws IOException {
        exportarPedidos(pedidos, Path.of(FICHERO_PEDIDOS));
    }

    /**
     * Escribe los pedidos en un fichero JSON.
     *
     * @param pedidos pedidos a exportar
     * @param ruta    fichero de destino (se sobrescribe)
     * @throws IOException si no se puede escribir el fichero
     * @throws NullPointerException si la lista o la ruta son {@code null}
     */
    public static void exportarPedidos(List<Pedido> pedidos, Path ruta) throws IOException {
        Objects.requireNonNull(pedidos, "La lista de pedidos no puede ser null");
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        try (Writer writer = Files.newBufferedWriter(ruta, StandardCharsets.UTF_8)) {
            GSON.toJson(pedidos, TIPO_LISTA_PEDIDOS, writer);
        }
    }

    /**
     * Lee los pedidos del fichero por defecto {@value #FICHERO_PEDIDOS}.
     *
     * @return los pedidos leídos
     * @throws IOException si no se puede leer o no es válido
     */
    public static List<Pedido> importarPedidos() throws IOException {
        return importarPedidos(Path.of(FICHERO_PEDIDOS));
    }

    /**
     * Lee los pedidos de un fichero JSON: los convierte, comprueba que cada uno esté completo y
     * vuelve a enlazar sus líneas. Un fichero vacío devuelve una lista vacía.
     *
     * @param ruta fichero a leer
     * @return los pedidos leídos
     * @throws IOException si no se puede leer, no es un JSON válido o algún pedido no es válido
     * @throws NullPointerException si la ruta es {@code null}
     */
    public static List<Pedido> importarPedidos(Path ruta) throws IOException {
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        List<Pedido> pedidos;
        try (Reader reader = Files.newBufferedReader(ruta, StandardCharsets.UTF_8)) {
            pedidos = GSON.fromJson(reader, TIPO_LISTA_PEDIDOS);
        } catch (JsonParseException e) {
            throw new IOException("El fichero " + ruta + " no tiene un formato JSON valido", e);
        }
        if (pedidos == null) {
            return List.of();
        }
        comprobarPedidos(pedidos, ruta);
        enlazarLineasConSuPedido(pedidos);
        return pedidos;
    }

    /**
     * Si un solo pedido no es válido se rechaza el fichero entero, diciendo cuál falla y por qué.
     *
     * @param pedidos pedidos leídos
     * @param ruta    fichero, para el mensaje de error
     * @throws IOException si algún pedido no es válido
     */
    private static void comprobarPedidos(List<Pedido> pedidos, Path ruta) throws IOException {
        for (int i = 0; i < pedidos.size(); i++) {
            comprobarPedido(pedidos.get(i), i + 1, ruta);
        }
    }

    /**
     * Comprueba que un pedido no sea {@code null} y tenga todos sus datos.
     *
     * @param pedido   pedido a comprobar
     * @param posicion posición en el fichero (desde 1), para el mensaje de error
     * @param ruta     fichero, para el mensaje de error
     * @throws IOException si el pedido no es válido
     */
    private static void comprobarPedido(Pedido pedido, int posicion, Path ruta) throws IOException {
        if (pedido == null) {
            throw new IOException("El fichero " + ruta + " contiene un pedido null en la posicion " + posicion);
        }
        try {
            pedido.comprobarQueEstaCompleto();
        } catch (IllegalStateException e) {
            throw new IOException("El fichero " + ruta + " tiene un pedido no valido en la posicion "
                    + posicion + ": " + e.getMessage(), e);
        }
    }

    /**
     * El pedido de cada línea no está en el JSON: se vuelve a enlazar al importar.
     *
     * @param pedidos pedidos importados
     */
    private static void enlazarLineasConSuPedido(List<Pedido> pedidos) {
        for (Pedido pedido : pedidos) {
            pedido.reenlazarLineas();
        }
    }
}
