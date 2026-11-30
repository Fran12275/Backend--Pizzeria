package org.pizzeria.model.pedido;

import org.pizzeria.model.Cliente;
import org.pizzeria.model.Pagable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class Pedido {
    private long id;
    private Date fecha;
    private EstadoPedido estado;
    private final List<LineaPedido> lineas = new ArrayList<>();
    // Se le suma cada linea al anadirla, con el precio de ese momento: si despues cambia el precio, el total no
    private BigDecimal precioTotal = BigDecimal.ZERO;
    // transient: Gson no puede crear una interfaz al importar, asi que se excluye del JSON
    private transient Pagable pagable;
    private final Cliente cliente;


    public Pedido(long id, Date fecha, Cliente cliente) {
        this.id = id;
        Objects.requireNonNull(fecha, "La fecha no puede ser null");
        // Copia: si quien pasa la fecha la cambia despues, el pedido no se ve afectado
        this.fecha = new Date(fecha.getTime());
        this.estado = EstadoPedido.PENDIENTE;
        this.cliente = Objects.requireNonNull(cliente, "El cliente no puede ser null");
    }

    // Para leer un pedido ya guardado: con el estado, el total, las lineas y el metodo de pago que tiene en la base de datos.
    // El metodo de pago es null si todavia no se ha pagado
    public Pedido(long id, Date fecha, Cliente cliente, EstadoPedido estado, BigDecimal precioTotal,
                  List<LineaPedido> lineas, Pagable pagable) {
        this(id, fecha, cliente);
        this.estado = Objects.requireNonNull(estado, "El estado no puede ser null");
        this.precioTotal = Objects.requireNonNull(precioTotal, "El precio total no puede ser null");
        this.lineas.addAll(Objects.requireNonNull(lineas, "La lista de líneas no puede ser null"));
        this.pagable = pagable;
        reenlazarLineas();
    }

    // La linea ya trae su precio (el del tamano elegido): el pedido solo suma su subtotal al total
    public void agregarLinea(LineaPedido linea) {
        if (linea == null) {
            throw new IllegalArgumentException("La línea de pedido no puede ser null");
        }
        comprobarQueEstaPendiente();
        lineas.add(linea);
        linea.setPedido(this);
        precioTotal = precioTotal.add(linea.getSubtotal());
    }

    // Se resta el mismo subtotal que se sumo al anadirla: el total sigue cuadrando aunque cambie el catalogo
    public void quitarLinea(LineaPedido linea) {
        if (linea == null) {
            throw new IllegalArgumentException("La línea de pedido no puede ser null");
        }
        comprobarQueEstaPendiente();
        if (!lineas.remove(linea)) {
            throw new IllegalArgumentException("La línea " + linea.getId() + " no es del pedido " + id);
        }
        linea.setPedido(null);
        precioTotal = precioTotal.subtract(linea.getSubtotal());
    }

    public Optional<LineaPedido> buscarLinea(long lineaId) {
        return lineas.stream()
                .filter(linea -> linea.getId() == lineaId)
                .findFirst();
    }

    public void pagar(Pagable metodoPago) {
        if (metodoPago == null) {
            throw new IllegalArgumentException("El método de pago no puede ser null");
        }
        comprobarQueEstaPendiente();
        if (lineas.isEmpty()) {
            throw new IllegalStateException("No se puede pagar un pedido sin líneas");
        }
        metodoPago.pagar(precioTotal);
        // Solo se guarda el método de pago y se finaliza si el cobro ha ido bien
        this.pagable = metodoPago;
        this.estado = EstadoPedido.FINALIZADO;
    }

    // Solo se puede cancelar un pedido pendiente: uno pagado o ya cancelado no cambia
    public void cancelar() {
        comprobarQueEstaPendiente();
        this.estado = EstadoPedido.CANCELADO;
    }

    // Solo se entrega un pedido pagado: ni uno pendiente, ni uno cancelado, ni uno ya entregado
    public void entregar() {
        if (estado != EstadoPedido.FINALIZADO) {
            throw new IllegalStateException("El pedido " + id + " está " + estado + ": solo se entrega un pedido pagado");
        }
        this.estado = EstadoPedido.ENTREGADO;
    }

    // Un pedido pagado o entregado es un cobro hecho y se conserva: solo se borran los pendientes o cancelados
    public void comprobarQueSePuedeBorrar() {
        if (estado == EstadoPedido.FINALIZADO || estado == EstadoPedido.ENTREGADO) {
            throw new IllegalStateException("El pedido " + id + " está " + estado + ": un pedido pagado o entregado no se borra");
        }
    }

    private void comprobarQueEstaPendiente() {
        if (estado != EstadoPedido.PENDIENTE) {
            throw new IllegalStateException("El pedido " + id + " ya no está pendiente");
        }
    }

    // Al importar con Gson las lineas llegan sin su pedido (es transient): aqui se vuelven a enlazar
    public void reenlazarLineas() {
        for (LineaPedido linea : lineas) {
            linea.setPedido(this);
        }
    }

    // Gson crea el pedido sin pasar por el constructor: al importar se comprueba que cumpla lo mismo que exige el constructor
    public void comprobarQueEstaCompleto() {
        comprobarQueExiste(fecha, "la fecha");
        comprobarQueExiste(estado, "el estado");
        comprobarQueExiste(precioTotal, "el precio total");
        comprobarQueExiste(cliente, "el cliente");
        comprobarQueExiste(lineas, "la lista de líneas");
        comprobarLineas();
    }

    private void comprobarQueExiste(Object dato, String nombre) {
        if (dato == null) {
            throw new IllegalStateException("Al pedido " + id + " le falta " + nombre);
        }
    }

    private void comprobarLineas() {
        for (int i = 0; i < lineas.size(); i++) {
            LineaPedido linea = lineas.get(i);
            if (linea == null || !linea.tieneDatosValidos()) {
                throw new IllegalStateException("La línea " + (i + 1) + " del pedido " + id
                        + " está vacía o tiene una cantidad o un precio no válidos");
            }
        }
    }

    public long getId() {
        return id;
    }

    // El id lo genera MySQL al guardar el pedido y solo se pone una vez
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("El pedido ya tiene el id " + this.id);
        }
        this.id = id;
    }

    public Date getFecha() {
        // Copia: quien la recibe no puede cambiar la fecha del pedido
        return new Date(fecha.getTime());
    }

    public EstadoPedido getEstado() {
        return estado;
    }

    public BigDecimal getPrecioTotal() {
        return precioTotal;
    }

    public List<LineaPedido> getLineas() {
        return List.copyOf(lineas);
    }

    public Pagable getPagable() {
        return pagable;
    }

    public Cliente getCliente() {
        return cliente;
    }


    @Override
    public String toString() {
        return "Pedido{" +
                "id=" + id +
                ", fecha=" + fecha +
                ", precioTotal=" + precioTotal +
                ", estado=" + estado +
                ", lineas=" + lineas.size() +
                '}';
    }
}


