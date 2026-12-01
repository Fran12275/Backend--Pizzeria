package org.pizzeria.model;

import java.math.BigDecimal;
import java.util.Locale;

// non-sealed, igual que PagoConTarjeta: una subclase sigue siendo un pago en efectivo
public non-sealed class PagoEnEfectivo implements Pagable{

    @Override
    public void pagar(BigDecimal cantidad) {
        if (cantidad == null || cantidad.signum() <= 0) {
            throw new IllegalArgumentException("La cantidad a pagar debe ser mayor que 0");
        }
        // Formato de España: el importe sale con coma decimal (17,00 €) en cualquier ordenador
        System.out.printf(Locale.of("es", "ES"), "Método de pago: EFECTIVO. El cliente entrega %.2f € en metálico al recibir el pedido.%n", cantidad);
    }
}
