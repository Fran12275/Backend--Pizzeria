package org.pizzeria.exception;

/**
 * Se intenta borrar un producto que ya se ha pedido (está en alguna línea de pedido).
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ProductoEnUsoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ProductoEnUsoException(String message) {
        super(message);
    }
}
