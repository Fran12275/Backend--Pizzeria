package org.pizzeria.model;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Pago con tarjeta. Se guarda en la base de datos como {@code TARJETA}.
 * <p>
 * Es {@code non-sealed}: se puede heredar (lo hace el pago falso de los tests) y la subclase
 * sigue siendo un pago con tarjeta.
 */
public non-sealed class PagoConTarjeta implements Pagable{

    /**
     * Simula el cobro con tarjeta mostrando el importe por consola,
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
        System.out.printf(Locale.of("es", "ES"), "Método de pago: TARJETA. Se cobran %.2f € con tarjeta.%n", cantidad);

    }
}
