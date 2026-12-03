package org.pizzeria.exception;

/**
 * El email o la contraseña del login no son correctos.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class CredencialesInvalidasException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public CredencialesInvalidasException(String message) {
        super(message);
    }
}
