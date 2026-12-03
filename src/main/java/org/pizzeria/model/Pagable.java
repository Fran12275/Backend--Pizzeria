package org.pizzeria.model;

import java.math.BigDecimal;

/**
 * Método de pago de un pedido.
 * <p>
 * Es {@code sealed}: solo se puede pagar con tarjeta o en efectivo, los dos métodos que MySQL
 * sabe guardar (columna {@code metodo_pago}). Un tercer {@code Pagable} no compila, así que nunca
 * se cobra con un método que después no se pueda guardar.
 */
public sealed interface Pagable permits PagoConTarjeta, PagoEnEfectivo {

    /**
     * Cobra la cantidad indicada.
     *
     * @param cantidad importe a cobrar; tiene que ser mayor que 0
     * @throws IllegalArgumentException si la cantidad es {@code null} o no es mayor que 0
     */
    void pagar(BigDecimal cantidad);
}

