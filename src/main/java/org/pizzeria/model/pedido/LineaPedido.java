package org.pizzeria.model.pedido;

import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * Línea de un pedido: un producto, la cantidad pedida y el tamaño elegido.
 * <p>
 * Guarda el precio de una unidad en el momento de pedirla: si después cambia el precio
 * del producto en el catálogo, la línea (y el total del pedido) no cambian.
 */
public class LineaPedido {
    private long id;
    private int cantidad;
    // Tamano elegido al pedirla: null en los productos que no tienen tamano (la pasta)
    private Size size;
    // Precio de una unidad al pedirla: si despues cambia en el catalogo, la linea no. Sirve para quitarla del total
    private BigDecimal precioUnitario;
    // transient: el pedido crearia un bucle (Pedido -> lineas -> pedido) y Producto es abstracta.
    // Por eso las lineas importadas llegan sin producto
    private transient Pedido pedido;
    private transient Producto producto;

    /**
     * Constructor vacío que solo usa Gson al importar.
     * Desde fuera hay que crear las líneas con producto y cantidad.
     */
    private LineaPedido(){

    }
    /**
     * Crea una línea nueva calculando su precio unitario con el precio actual del producto en ese tamaño.
     *
     * @param id       id de la línea (0 si todavía no está guardada)
     * @param cantidad unidades pedidas; tiene que ser mayor que 0
     * @param producto producto pedido (no puede ser {@code null})
     * @param size     tamaño elegido; {@code null} en la pasta, que no tiene tamaño
     * @throws IllegalArgumentException si la cantidad no es válida o el producto no se vende en ese tamaño
     * @throws NullPointerException     si el producto es {@code null}
     */
    public LineaPedido(long id, int cantidad, Producto producto, Size size) {
        this.producto = Objects.requireNonNull(producto, "El producto no puede ser null");
        this.cantidad = validarCantidad(cantidad);
        this.precioUnitario = producto.getPrecio(size);
        this.size = size;
        this.id = id;
    }

    /**
     * Crea una línea ya guardada en la base de datos. Su precio es el que se guardó al pedirla,
     * no se vuelve a calcular.
     *
     * @param id             id de la línea en la base de datos
     * @param cantidad       unidades pedidas; tiene que ser mayor que 0
     * @param producto       producto pedido (no puede ser {@code null})
     * @param size           tamaño elegido ({@code null} en la pasta)
     * @param precioUnitario precio de una unidad al pedirla; tiene que ser mayor que 0
     * @throws IllegalArgumentException si la cantidad o el precio no son válidos
     * @throws NullPointerException     si el producto es {@code null}
     */
    public LineaPedido(long id, int cantidad, Producto producto, Size size, BigDecimal precioUnitario) {
        this.producto = Objects.requireNonNull(producto, "El producto no puede ser null");
        this.cantidad = validarCantidad(cantidad);
        if (precioUnitario == null || precioUnitario.signum() <= 0) {
            throw new IllegalArgumentException("El precio unitario debe ser mayor que 0");
        }
        this.precioUnitario = precioUnitario;
        this.size = size;
        this.id = id;
    }

    /**
     * Comprueba que la cantidad sea mayor que 0.
     *
     * @param cantidad cantidad a comprobar
     * @return la misma cantidad, si es válida
     * @throws IllegalArgumentException si la cantidad es 0 o negativa
     */
    private static int validarCantidad(int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que 0");
        }
        return cantidad;
    }

    /**
     * Gson crea la línea sin pasar por el constructor: al importar se comprueba con este
     * método que sus datos sean válidos.
     *
     * @return {@code true} si la cantidad y el precio unitario son mayores que 0
     */
    boolean tieneDatosValidos() {
        return cantidad > 0 && precioUnitario != null && precioUnitario.signum() > 0;
    }


    /**
     * @return el pedido al que pertenece la línea, o {@code null} si no está en ninguno
     */
    public Pedido getPedido(){return pedido;}
    /**
     * Indica a qué pedido pertenece la línea. Sin {@code public}: solo
     * {@link Pedido} (mismo paquete) puede llamarlo.
     *
     * @param pedido pedido de la línea, o {@code null} al quitarla
     */
    void setPedido(Pedido pedido) {this.pedido = pedido;}

    /**
     * @return el id de la línea (0 si todavía no está guardada)
     */
    public long getId() {return id;}

    /**
     * Pone el id que genera MySQL al guardar la línea. Solo se puede poner una vez.
     *
     * @param id id generado por la base de datos
     * @throws IllegalStateException si la línea ya tenía id
     */
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("La línea ya tiene el id " + this.id);
        }
        this.id = id;
    }

    /**
     * @return las unidades pedidas
     */
    public int getCantidad() {return cantidad;}

    /**
     * Devuelve un {@code Optional} y no {@code null}: quien lo usa no puede olvidarse de que
     * la pasta no tiene tamaño.
     *
     * @return el tamaño elegido, o vacío si el producto no tiene tamaño
     */
    public Optional<Size> getSize() {return Optional.ofNullable(size);}

    /**
     * @return el precio de una unidad en el momento de pedirla
     */
    public BigDecimal getPrecioUnitario() {return precioUnitario;}

    /**
     * Lo que suma la línea en el total del pedido (y lo que hay que restar al quitarla).
     *
     * @return precio unitario × cantidad
     */
    public BigDecimal getSubtotal() {return precioUnitario.multiply(BigDecimal.valueOf(cantidad));}

    /**
     * @return el producto pedido ({@code null} en las líneas importadas de JSON)
     */
    public Producto getProducto() {return producto;}
}