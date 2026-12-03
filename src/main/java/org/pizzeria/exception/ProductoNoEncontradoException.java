package org.pizzeria.exception;

/**
 * No existe ningún producto con el id indicado.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ProductoNoEncontradoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ProductoNoEncontradoException(String message) {
        super(message);
    }
}
