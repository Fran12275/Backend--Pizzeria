package org.pizzeria.exception;

/**
 * Ya existe otro ingrediente con ese nombre (sin distinguir mayúsculas).
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class IngredienteYaExisteException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public IngredienteYaExisteException(String message) {
        super(message);
    }
}
