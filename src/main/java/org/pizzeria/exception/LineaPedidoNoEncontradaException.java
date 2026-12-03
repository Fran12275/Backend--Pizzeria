package org.pizzeria.exception;

/**
 * El pedido no tiene ninguna línea con el id indicado.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class LineaPedidoNoEncontradaException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public LineaPedidoNoEncontradaException(String message) {
        super(message);
    }
}
