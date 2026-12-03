package org.pizzeria.model.product;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.opencsv.bean.CsvBindByName;
import com.opencsv.bean.CsvIgnore;

import java.util.Objects;

/**
 * Ingrediente que llevan las pizzas y las pastas, con su stock disponible.
 * <p>
 * Se guarda en la tabla {@code ingrediente} y se puede importar/exportar en CSV
 * (columnas "Nombre" y "Stock disponible") o en JSON dentro de un producto.
 * Las validaciones se hacen en {@code IngredienteController} y no aquí, porque OpenCSV
 * crea los ingredientes con el constructor vacío y los setters.
 */
public class Ingrediente {
    @CsvIgnore
    private long id;
    @CsvBindByName(column = "Nombre")
    private String nombre;
    @CsvBindByName(column = "Stock disponible")
    private int stock;

    /**
     * Constructor vacío que usa OpenCSV al importar el CSV.
     */
    public Ingrediente() {
    }

    /**
     * Crea un ingrediente.
     *
     * @param id     id en la base de datos (0 si todavía no está guardado)
     * @param nombre nombre del ingrediente (único)
     * @param stock  unidades disponibles
     */
    public Ingrediente(long id, String nombre, int stock) {
        this.id = id;
        this.nombre = nombre;
        this.stock = stock;
    }
    /**
     * Constructor que usa Jackson al importar desde JSON (sin id).
     *
     * @param nombre nombre del ingrediente
     * @param stock  unidades disponibles
     */
    @JsonCreator
    public Ingrediente(@JsonProperty("nombre") String nombre,
                       @JsonProperty("stock") int stock) {
        this(0, nombre, stock);
    }

    /**
     * @return el id del ingrediente (0 si todavía no está guardado). No sale en el JSON
     */
    @JsonIgnore
    public long getId() {return id;}
    /**
     * Pone el id que genera MySQL al guardar el ingrediente. Solo se puede poner una vez:
     * cambiarlo después rompería {@code equals}/{@code hashCode}.
     *
     * @param id id generado por la base de datos
     * @throws IllegalStateException si el ingrediente ya tenía id
     */
    @JsonIgnore
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("El ingrediente ya tiene el id " + this.id);
        }
        this.id = id;
    }

    /**
     * @return el nombre del ingrediente
     */
    public String getNombre() {return nombre;}
    /**
     * @param nombre nuevo nombre del ingrediente
     */
    public void setNombre(String nombre) {this.nombre = nombre;}

    /**
     * @return las unidades disponibles
     */
    public int getStock() {return stock;}
    /**
     * @param stock nuevas unidades disponibles
     */
    public void setStock(int stock) {this.stock = stock;}

    /**
     * @return texto con el id, nombre y stock
     */
    @Override
    public String toString() {
        return "Ingrediente{" +
                "id=" + id +
                ", nombre='" + nombre + '\'' +
                ", stock=" + stock +
                '}';
    }

    /**
     * Dos objetos son iguales si tienen el mismo id asignado.
     * Un objeto con id 0 (todavía sin guardar) solo es igual a sí mismo.
     *
     * @param o objeto con el que se compara
     * @return {@code true} si representan la misma fila de la base de datos
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Ingrediente that)) return false;
        // id 0 = todavia sin id asignado: solo es igual a si mismo
        return id != 0 && id == that.id;
    }

    /**
     * Hash coherente con {@link #equals(Object)}: se calcula con el id y,
     * si todavía no tiene id, cada objeto usa su propio hash de identidad.
     *
     * @return el código hash
     */
    @Override
    public int hashCode() {
        // Coherente con equals: sin id, cada objeto tiene su propio hash
        return id != 0 ? Objects.hashCode(id) : System.identityHashCode(this);
    }
}

