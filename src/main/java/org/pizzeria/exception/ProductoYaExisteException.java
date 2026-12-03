package org.pizzeria.exception;

/**
 * Ya existe otro producto con ese nombre (sin distinguir mayúsculas).
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ProductoYaExisteException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ProductoYaExisteException(String message) {
        super(message);
    }
}
