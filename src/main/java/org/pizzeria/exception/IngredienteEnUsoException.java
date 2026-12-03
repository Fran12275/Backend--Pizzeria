package org.pizzeria.exception;

/**
 * Se intenta borrar un ingrediente que lleva algún producto.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class IngredienteEnUsoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public IngredienteEnUsoException(String message) {
        super(message);
    }
}
