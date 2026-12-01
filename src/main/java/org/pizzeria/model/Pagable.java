package org.pizzeria.model;

import java.math.BigDecimal;

// sealed: solo se puede pagar con tarjeta o en efectivo, los dos metodos que MySQL sabe guardar.
// Un tercer Pagable no compila, asi que nunca se cobra con un metodo que despues no se pueda guardar
public sealed interface Pagable permits PagoConTarjeta, PagoEnEfectivo {

    void pagar(BigDecimal cantidad);
}

