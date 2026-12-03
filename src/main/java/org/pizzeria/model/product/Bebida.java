package org.pizzeria.model.product;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;

/**
 * Bebida: se vende en uno o varios tamaños, cada uno con su precio. No lleva ingredientes.
 */
public class Bebida extends Producto {
    // Precio de cada tamano en el que se vende
    private final Map<Size, BigDecimal> configuraciones;

    /**
     * Crea una bebida.
     *
     * @param id              id del producto (0 si todavía no está guardado)
     * @param nombre          nombre de la bebida
     * @param configuraciones precio de cada tamaño en el que se vende
     * @throws IllegalArgumentException si no hay tamaños o algún precio no es válido
     */
    public Bebida(long id, String nombre, Map<Size, BigDecimal> configuraciones) {
        super(id, nombre);
        this.configuraciones = copiarConfiguraciones(configuraciones);
    }

    /**
     * Constructor que usa Jackson al importar productos desde JSON (sin id).
     *
     * @param nombre          nombre de la bebida
     * @param configuraciones precio de cada tamaño
     */
    @JsonCreator
    public Bebida(@JsonProperty("nombre") String nombre,
                  @JsonProperty("configuraciones") Map<Size, BigDecimal> configuraciones) {
        this(0, nombre, configuraciones);
    }

    /**
     * @return los precios por tamaño, en un mapa que no se puede modificar
     */
    public Map<Size, BigDecimal> getConfiguraciones() {
        return Collections.unmodifiableMap(configuraciones);
    }

    /**
     * {@inheritDoc}
     * <p>
     * Busca el precio en sus configuraciones: hay que indicar un tamaño en el que se venda.
     */
    @Override
    public BigDecimal getPrecio(Size size) {
        return precioSegunTamanyo(configuraciones, size);
    }

    /**
     * @return "Bebida"
     */
    @Override
    public String getTipo() {
        return "Bebida";
    }
}
