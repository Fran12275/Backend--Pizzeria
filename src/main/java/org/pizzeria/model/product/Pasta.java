package org.pizzeria.model.product;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pasta: no tiene tamaño, tiene un único precio y lleva al menos un ingrediente.
 * Puede ser vegana.
 */
public class Pasta extends Producto {
    // La pasta no tiene tamano: un solo precio
    private final BigDecimal precio;
    private final List<Ingrediente> ingredientes = new ArrayList<>();
    // Por defecto false (no vegana): no va en el constructor y se cambia con setVegano
    private boolean vegano;

    /**
     * Crea una pasta.
     *
     * @param id           id del producto (0 si todavía no está guardado)
     * @param nombre       nombre de la pasta
     * @param precio       precio único (mayor que 0)
     * @param ingredientes ingredientes (al menos uno, ninguno {@code null})
     * @throws IllegalArgumentException si el precio o los ingredientes no son válidos
     */
    public Pasta(long id, String nombre, BigDecimal precio, List<Ingrediente> ingredientes){
        super(id, nombre);
        this.precio = validarPrecio(precio);
        if (ingredientes == null || ingredientes.isEmpty()){
            throw new IllegalArgumentException("La pasta debe tener al menos un ingrediente");
        }
        if (ingredientes.stream().anyMatch(Objects::isNull)){
            throw new IllegalArgumentException("Ningún ingrediente de la pasta puede ser null");
        }
        this.ingredientes.addAll(ingredientes);
    }

    /**
     * Constructor que usa Jackson al importar productos desde JSON (sin id).
     *
     * @param nombre       nombre de la pasta
     * @param precio       precio único
     * @param ingredientes ingredientes de la pasta
     */
    @JsonCreator
    public Pasta(@JsonProperty("nombre") String nombre,
                 @JsonProperty("precio") BigDecimal precio,
                 @JsonProperty("ingredientes") List<Ingrediente> ingredientes) {
        this(0, nombre, precio, ingredientes);
    }

    /**
     * @return el precio único de la pasta
     */
    public BigDecimal getPrecio() {return precio;}

    /**
     * {@inheritDoc}
     * <p>
     * La pasta no tiene tamaño: pedirla con uno es un error, no se ignora.
     *
     * @throws IllegalArgumentException si el tamaño no es {@code null}
     */
    @Override
    public BigDecimal getPrecio(Size size) {
        if (size != null) {
            throw new IllegalArgumentException("Pasta " + getNombre() + " no se vende por tamaños");
        }
        return precio;
    }

    /**
     * @return copia inmutable de los ingredientes
     */
    public List<Ingrediente> getIngredientes()  {return List.copyOf(ingredientes);}
    /**
     * Añade un ingrediente a la pasta.
     *
     * @param ingrediente ingrediente a añadir
     * @throws NullPointerException si es {@code null}
     */
    public void addIngrediente(Ingrediente ingrediente) {ingredientes.add(Objects.requireNonNull(ingrediente, "El ingrediente no puede ser null"));}

    /**
     * @return {@code true} si la pasta es vegana (por defecto {@code false})
     */
    public boolean isVegano() {return vegano;}
    /**
     * @param vegano si la pasta es vegana
     */
    public void setVegano(boolean vegano) {this.vegano = vegano;}

    /**
     * @return "Pasta"
     */
    @Override
    public String getTipo() {
        return "Pasta";
    }


}