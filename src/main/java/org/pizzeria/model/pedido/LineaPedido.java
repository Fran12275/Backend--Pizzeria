package org.pizzeria.model.pedido;

import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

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

    // Solo lo usa Gson al importar: desde fuera hay que crear las lineas con producto y cantidad
    private LineaPedido(){

    }
    // En la pasta el tamano es null. Si el producto no se vende en ese tamano, la linea no se crea
    public LineaPedido(long id, int cantidad, Producto producto, Size size) {
        this.producto = Objects.requireNonNull(producto, "El producto no puede ser null");
        this.cantidad = validarCantidad(cantidad);
        this.precioUnitario = producto.getPrecio(size);
        this.size = size;
        this.id = id;
    }

    // Para leer una linea ya guardada: su precio es el que se guardo al pedirla, no se vuelve a calcular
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

    private static int validarCantidad(int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que 0");
        }
        return cantidad;
    }

    // Gson crea la linea sin pasar por el constructor: al importar se comprueba que sus datos sean validos
    boolean tieneDatosValidos() {
        return cantidad > 0 && precioUnitario != null && precioUnitario.signum() > 0;
    }


    public Pedido getPedido(){return pedido;}
    // Sin public: solo Pedido (mismo paquete) puede decir a que pedido pertenece la linea
    void setPedido(Pedido pedido) {this.pedido = pedido;}

    public long getId() {return id;}

    // El id lo genera MySQL al guardar la linea y solo se pone una vez
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("La línea ya tiene el id " + this.id);
        }
        this.id = id;
    }

    public int getCantidad() {return cantidad;}

    // Optional y no null: quien lo usa no puede olvidarse de que la pasta no tiene tamano
    public Optional<Size> getSize() {return Optional.ofNullable(size);}

    public BigDecimal getPrecioUnitario() {return precioUnitario;}

    // Lo que suma la linea en el total del pedido (y lo que habria que restar al quitarla)
    public BigDecimal getSubtotal() {return precioUnitario.multiply(BigDecimal.valueOf(cantidad));}

    public Producto getProducto() {return producto;}
}