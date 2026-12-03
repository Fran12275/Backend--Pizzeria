package org.pizzeria.model.pedido;

/**
 * Estados por los que pasa un pedido.
 * <pre>
 * PENDIENTE --pagar--&gt; FINALIZADO --entregar--&gt; ENTREGADO
 *     |
 *     +--cancelar--&gt; CANCELADO
 * </pre>
 * Solo un pedido {@code PENDIENTE} admite cambios en sus líneas.
 */
public enum EstadoPedido {
    PENDIENTE,
    FINALIZADO,
    ENTREGADO,
    CANCELADO
}

