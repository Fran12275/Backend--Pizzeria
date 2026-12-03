package org.pizzeria.model.product;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Producto del catálogo de la pizzería: {@link Pizza}, {@link Pasta} o {@link Bebida}.
 * <p>
 * En la base de datos se usa herencia <i>Joined</i>: los datos comunes en la tabla {@code producto}
 * y los de cada tipo en {@code pizza}, {@code pasta} o {@code bebida}, con el mismo id.
 * <p>
 * En JSON (Jackson) el campo {@code "tipo"} indica de qué clase es cada producto.
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.PROPERTY,
        property = "tipo" // Este campo aparecerá en el JSON
)
@JsonSubTypes({
        @JsonSubTypes.Type(value = Pizza.class, name = "pizza"),
        @JsonSubTypes.Type(value = Bebida.class, name = "bebida"),
        @JsonSubTypes.Type(value = Pasta.class, name = "pasta"),
})
public abstract class Producto {

    @JsonIgnore
    private long id;
    private String nombre;

    /**
     * Crea la parte común de cualquier producto.
     *
     * @param id     id del producto (0 si todavía no está guardado)
     * @param nombre nombre del producto (único en el catálogo)
     */
    protected Producto(long id, String nombre){
        this.id = id;
        this.nombre = nombre;
    }

    /**
     * Precio de una unidad en ese tamaño: lo usa el pedido al añadir una línea.
     * Pizza y Bebida lo buscan en sus configuraciones; la pasta no tiene tamaño y siempre cuesta lo mismo.
     *
     * @param size tamaño elegido ({@code null} para la pasta)
     * @return el precio de una unidad
     * @throws IllegalArgumentException si el producto no se vende en ese tamaño
     */
    public abstract BigDecimal getPrecio(Size size);

    /**
     * Misma regla para todos los precios: obligatorio y mayor que 0.
     *
     * @param precio precio a comprobar
     * @return el mismo precio, si es válido
     * @throws IllegalArgumentException si es {@code null} o no es mayor que 0
     */
    protected static BigDecimal validarPrecio(BigDecimal precio) {
        if (precio == null || precio.signum() <= 0) {
            throw new IllegalArgumentException("El precio debe ser mayor que 0");
        }
        return precio;
    }

    /**
     * Valida y copia los precios por tamaño de una pizza o una bebida: al menos un tamaño, ningún
     * tamaño {@code null} y cada precio mayor que 0. Se copia en un {@code EnumMap}: quien pasó el
     * mapa ya no puede cambiarlo y los tamaños quedan en orden.
     *
     * @param configuraciones precio de cada tamaño
     * @return copia validada del mapa
     * @throws IllegalArgumentException si el mapa está vacío o tiene datos no válidos
     */
    protected static Map<Size, BigDecimal> copiarConfiguraciones(Map<Size, BigDecimal> configuraciones) {
        if (configuraciones == null || configuraciones.isEmpty()) {
            throw new IllegalArgumentException("Debe tener al menos un tamaño con su precio");
        }
        Map<Size, BigDecimal> copia = new EnumMap<>(Size.class);
        for (Map.Entry<Size, BigDecimal> configuracion : configuraciones.entrySet()) {
            if (configuracion.getKey() == null) {
                throw new IllegalArgumentException("Ningún tamaño puede ser null");
            }
            copia.put(configuracion.getKey(), validarPrecio(configuracion.getValue()));
        }
        return copia;
    }

    /**
     * Busca el precio de un tamaño (para Pizza y Bebida): hay que indicar un tamaño y que se venda en él.
     *
     * @param configuraciones precio de cada tamaño del producto
     * @param size            tamaño elegido
     * @return el precio de ese tamaño
     * @throws IllegalArgumentException si el tamaño es {@code null} o el producto no se vende en él
     */
    protected BigDecimal precioSegunTamanyo(Map<Size, BigDecimal> configuraciones, Size size) {
        if (size == null) {
            throw new IllegalArgumentException(getTipo() + " " + nombre + " necesita un tamaño");
        }
        BigDecimal precio = configuraciones.get(size);
        if (precio == null) {
            throw new IllegalArgumentException(getTipo() + " " + nombre + " no se vende en tamaño " + size);
        }
        return precio;
    }


    /**
     * @return el id del producto (0 si todavía no está guardado)
     */
    public long getId() {
        return id;
    }

    /**
     * Pone el id que genera MySQL al guardar el producto. Solo se puede poner una vez:
     * cambiarlo después rompería {@code equals}/{@code hashCode}.
     *
     * @param id id generado por la base de datos
     * @throws IllegalStateException si el producto ya tenía id
     */
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("El producto ya tiene el id " + this.id);
        }
        this.id = id;
    }

    /**
     * @return el nombre del producto
     */
    public String getNombre() {
        return nombre;
    }

    /**
     * @param nombre nuevo nombre del producto
     */
    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    /**
     * @return el tipo de producto para mostrarlo: "Pizza", "Pasta" o "Bebida"
     */
    @JsonIgnore
    public abstract String getTipo();

    /**
     * Dos productos son iguales si son de la misma clase y tienen el mismo id asignado.
     * Un producto con id 0 (todavía sin guardar) solo es igual a sí mismo.
     *
     * @param o objeto con el que se compara
     * @return {@code true} si representan el mismo producto guardado
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        Producto otro = (Producto) o;
        // id 0 = todavia sin id asignado: solo es igual a si mismo
        return this.id != 0 && this.id == otro.id;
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
        return this.id != 0 ? Objects.hash(this.id) : System.identityHashCode(this);
    }

    /**
     * @return texto con el tipo, id y nombre
     */
    @Override
    public String toString() {
        return getTipo() + "{" +
                "id=" + id +
                ", nombre='" + nombre + '\'' +
                '}';
    }
}