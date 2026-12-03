package org.pizzeria.exception;

/**
 * No existe ningún cliente con el id indicado.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ClienteNoEncontradoException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ClienteNoEncontradoException(String message) {
        super(message);
    }
}
