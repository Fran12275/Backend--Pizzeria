package org.pizzeria.model;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Pago en efectivo al recibir el pedido. Se guarda en la base de datos como {@code EFECTIVO}.
 * <p>
 * Es {@code non-sealed}, igual que {@link PagoConTarjeta}: una subclase sigue siendo un pago en efectivo.
 */
public non-sealed class PagoEnEfectivo implements Pagable{

    /**
     * Simula el cobro en efectivo mostrando el importe por consola,
     * con formato de España (coma decimal: 17,00 €) en cualquier ordenador.
     *
     * @param cantidad importe a cobrar; tiene que ser mayor que 0
     * @throws IllegalArgumentException si la cantidad es {@code null} o no es mayor que 0
     */
    @Override
    public void pagar(BigDecimal cantidad) {
        if (cantidad == null || cantidad.signum() <= 0) {
            throw new IllegalArgumentException("La cantidad a pagar debe ser mayor que 0");
        }
        // Formato de España: el importe sale con coma decimal (17,00 €) en cualquier ordenador
        System.out.printf(Locale.of("es", "ES"), "Método de pago: EFECTIVO. El cliente entrega %.2f € en metálico al recibir el pedido.%n", cantidad);
    }
}
