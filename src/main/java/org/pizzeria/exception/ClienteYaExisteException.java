package org.pizzeria.exception;

/**
 * Se intenta registrar un cliente con un email o un DNI que ya usa otro cliente.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ClienteYaExisteException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ClienteYaExisteException(String message) {
        super(message);
    }
}
