package org.pizzeria.exception;

/**
 * Se intenta borrar un cliente que tiene pedidos: sus pedidos son el historial y no se pierden.
 * <p>
 * Es una excepción comprobada: la lanzan los controladores y quien los llama está obligado a tratarla.
 */
public class ClienteConPedidosException extends Exception {
    /**
     * @param message explicación del error, para mostrarla al usuario
     */
    public ClienteConPedidosException(String message) {
        super(message);
    }
}
