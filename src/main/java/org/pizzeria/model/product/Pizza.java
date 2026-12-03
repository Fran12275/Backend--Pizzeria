package org.pizzeria.model.product;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;


/**
 * Pizza: se vende en uno o varios tamaños, cada uno con su precio, y lleva
 * al menos un ingrediente. Puede ser vegana.
 */
public class Pizza extends Producto {
    // Precio de cada tamano en el que se vende
    private final Map<Size, BigDecimal> configuraciones;
    private final List<Ingrediente> ingredientes = new ArrayList<>();
    // Por defecto false (no vegana): no va en el constructor y se cambia con setVegano
    private boolean vegano;

    /**
     * Crea una pizza.
     *
     * @param id              id del producto (0 si todavía no está guardado)
     * @param nombre          nombre de la pizza
     * @param configuraciones precio de cada tamaño en el que se vende
     * @param ingredientes    ingredientes (al menos uno, ninguno {@code null})
     * @throws IllegalArgumentException si faltan tamaños o ingredientes, o algún dato no es válido
     */
    public Pizza(long id, String nombre, Map<Size, BigDecimal> configuraciones, List<Ingrediente> ingredientes) {
        super(id, nombre);
        this.configuraciones = copiarConfiguraciones(configuraciones);
        if (ingredientes == null || ingredientes.isEmpty()) {
            throw new IllegalArgumentException("La pizza debe tener al menos un ingrediente");
        }
        if (ingredientes.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Ningún ingrediente de la pizza puede ser null");
        }
        this.ingredientes.addAll(ingredientes);
    }
    /**
     * Constructor que usa Jackson al importar productos desde JSON (sin id).
     *
     * @param nombre          nombre de la pizza
     * @param configuraciones precio de cada tamaño
     * @param ingredientes    ingredientes de la pizza
     */
    @JsonCreator
    public Pizza(@JsonProperty("nombre") String nombre,
                 @JsonProperty("configuraciones") Map<Size, BigDecimal> configuraciones,
                 @JsonProperty("ingredientes") List<Ingrediente> ingredientes) {
        this(0, nombre, configuraciones, ingredientes);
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
     * @return copia inmutable de los ingredientes
     */
    public List<Ingrediente> getIngredientes() {
        return List.copyOf(ingredientes);
    }

    /**
     * Añade un ingrediente a la pizza.
     *
     * @param ingrediente ingrediente a añadir
     * @throws NullPointerException si es {@code null}
     */
    public void addIngrediente(Ingrediente ingrediente) {
        ingredientes.add(Objects.requireNonNull(ingrediente, "El ingrediente no puede ser null"));
    }

    /**
     * @return {@code true} si la pizza es vegana (por defecto {@code false})
     */
    public boolean isVegano() {
        return vegano;
    }

    /**
     * @param vegano si la pizza es vegana
     */
    public void setVegano(boolean vegano) {
        this.vegano = vegano;
    }

    /**
     * @return "Pizza"
     */
    @Override
    public String getTipo() {
        return "Pizza";
    }


}
