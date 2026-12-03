package org.pizzeria.exception;

/**
 * No existe ningún ingrediente con el id indicado.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class IngredienteNoEncontradoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public IngredienteNoEncontradoException(String message) {
        super(message);
    }
}
