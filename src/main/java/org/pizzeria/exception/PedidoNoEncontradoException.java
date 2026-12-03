package org.pizzeria.exception;

/**
 * No existe el pedido buscado: ni con ese id, ni pendiente para ese cliente.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class PedidoNoEncontradoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public PedidoNoEncontradoException(String message) {
        super(message);
    }
}
