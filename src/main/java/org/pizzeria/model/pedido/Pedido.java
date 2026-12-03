package org.pizzeria.model.pedido;

import org.pizzeria.model.Cliente;
import org.pizzeria.model.Pagable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pedido de un cliente: sus líneas, el total, el estado y el método de pago.
 * <p>
 * Esta clase contiene las reglas del pedido (qué se puede hacer en cada estado). El
 * controlador lee el pedido de MySQL, lo cambia con estos métodos y guarda el cambio con el DAO.
 * <p>
 * Flujo normal: se crea {@code PENDIENTE} al añadir la primera línea, se añaden o quitan
 * líneas (el total se recalcula), y al final se paga ({@code FINALIZADO}) o se cancela
 * ({@code CANCELADO}). Un pedido pagado se puede entregar ({@code ENTREGADO}).
 */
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


    /**
     * Crea un pedido nuevo, vacío y en estado {@code PENDIENTE}.
     *
     * @param id      id del pedido (0 si todavía no está guardado)
     * @param fecha   fecha del pedido; se guarda una copia para que no se pueda cambiar desde fuera
     * @param cliente cliente que hace el pedido
     * @throws NullPointerException si la fecha o el cliente son {@code null}
     */
    public Pedido(long id, Date fecha, Cliente cliente) {
        this.id = id;
        Objects.requireNonNull(fecha, "La fecha no puede ser null");
        // Copia: si quien pasa la fecha la cambia despues, el pedido no se ve afectado
        this.fecha = new Date(fecha.getTime());
        this.estado = EstadoPedido.PENDIENTE;
        this.cliente = Objects.requireNonNull(cliente, "El cliente no puede ser null");
    }

    /**
     * Crea un pedido ya guardado en la base de datos, con su estado, total, líneas y método de pago.
     *
     * @param id          id del pedido en la base de datos
     * @param fecha       fecha del pedido
     * @param cliente     cliente del pedido
     * @param estado      estado guardado
     * @param precioTotal total guardado
     * @param lineas      líneas del pedido
     * @param pagable     método de pago, o {@code null} si todavía no se ha pagado
     * @throws NullPointerException si falta algún dato obligatorio
     */
    public Pedido(long id, Date fecha, Cliente cliente, EstadoPedido estado, BigDecimal precioTotal,
                  List<LineaPedido> lineas, Pagable pagable) {
        this(id, fecha, cliente);
        this.estado = Objects.requireNonNull(estado, "El estado no puede ser null");
        this.precioTotal = Objects.requireNonNull(precioTotal, "El precio total no puede ser null");
        this.lineas.addAll(Objects.requireNonNull(lineas, "La lista de líneas no puede ser null"));
        this.pagable = pagable;
        reenlazarLineas();
    }

    /**
     * Añade una línea al pedido y suma su subtotal al total. La línea ya trae su
     * precio (el del tamaño elegido).
     *
     * @param linea línea a añadir
     * @throws IllegalArgumentException si la línea es {@code null}
     * @throws IllegalStateException    si el pedido ya no está pendiente
     */
    public void agregarLinea(LineaPedido linea) {
        if (linea == null) {
            throw new IllegalArgumentException("La línea de pedido no puede ser null");
        }
        comprobarQueEstaPendiente();
        lineas.add(linea);
        linea.setPedido(this);
        precioTotal = precioTotal.add(linea.getSubtotal());
    }

    /**
     * Quita una línea del pedido y resta el mismo subtotal que se sumó al añadirla:
     * el total sigue cuadrando aunque cambie el catálogo.
     *
     * @param linea línea a quitar
     * @throws IllegalArgumentException si la línea es {@code null} o no es de este pedido
     * @throws IllegalStateException    si el pedido ya no está pendiente
     */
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

    /**
     * Busca una línea del pedido por su id.
     *
     * @param lineaId id de la línea
     * @return la línea, o vacío si el pedido no tiene ninguna con ese id
     */
    public Optional<LineaPedido> buscarLinea(long lineaId) {
        return lineas.stream()
                .filter(linea -> linea.getId() == lineaId)
                .findFirst();
    }

    /**
     * Cobra el total con el método de pago indicado y pasa el pedido a {@code FINALIZADO}.
     * Solo se guarda el método de pago y se finaliza si el cobro ha ido bien.
     *
     * @param metodoPago tarjeta o efectivo
     * @throws IllegalArgumentException si el método de pago es {@code null}
     * @throws IllegalStateException    si el pedido no está pendiente o no tiene líneas
     */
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

    /**
     * Pasa el pedido a {@code CANCELADO}. Solo se puede cancelar un pedido pendiente:
     * uno pagado o ya cancelado no cambia.
     *
     * @throws IllegalStateException si el pedido no está pendiente
     */
    public void cancelar() {
        comprobarQueEstaPendiente();
        this.estado = EstadoPedido.CANCELADO;
    }

    /**
     * Pasa el pedido a {@code ENTREGADO}. Solo se entrega un pedido pagado: ni uno
     * pendiente, ni uno cancelado, ni uno ya entregado.
     *
     * @throws IllegalStateException si el pedido no está {@code FINALIZADO}
     */
    public void entregar() {
        if (estado != EstadoPedido.FINALIZADO) {
            throw new IllegalStateException("El pedido " + id + " está " + estado + ": solo se entrega un pedido pagado");
        }
        this.estado = EstadoPedido.ENTREGADO;
    }

    /**
     * Comprueba que el pedido se pueda borrar. Un pedido pagado o entregado es un cobro
     * hecho y se conserva: solo se borran los pendientes o cancelados.
     *
     * @throws IllegalStateException si el pedido está {@code FINALIZADO} o {@code ENTREGADO}
     */
    public void comprobarQueSePuedeBorrar() {
        if (estado == EstadoPedido.FINALIZADO || estado == EstadoPedido.ENTREGADO) {
            throw new IllegalStateException("El pedido " + id + " está " + estado + ": un pedido pagado o entregado no se borra");
        }
    }

    /**
     * Comprueba que el pedido siga pendiente antes de cambiarlo.
     *
     * @throws IllegalStateException si el pedido ya no está pendiente
     */
    private void comprobarQueEstaPendiente() {
        if (estado != EstadoPedido.PENDIENTE) {
            throw new IllegalStateException("El pedido " + id + " ya no está pendiente");
        }
    }

    /**
     * Hace que cada línea apunte a este pedido. Al importar con Gson las líneas llegan
     * sin su pedido (es {@code transient}): aquí se vuelven a enlazar.
     */
    public void reenlazarLineas() {
        for (LineaPedido linea : lineas) {
            linea.setPedido(this);
        }
    }

    /**
     * Gson crea el pedido sin pasar por el constructor: al importar se comprueba con este
     * método que cumpla lo mismo que exige el constructor.
     *
     * @throws IllegalStateException si falta algún dato o alguna línea no es válida
     */
    public void comprobarQueEstaCompleto() {
        comprobarQueExiste(fecha, "la fecha");
        comprobarQueExiste(estado, "el estado");
        comprobarQueExiste(precioTotal, "el precio total");
        comprobarQueExiste(cliente, "el cliente");
        comprobarQueExiste(lineas, "la lista de líneas");
        comprobarLineas();
    }

    /**
     * Comprueba que un dato obligatorio no sea {@code null}.
     *
     * @param dato   valor a comprobar
     * @param nombre nombre del dato, para el mensaje de error
     * @throws IllegalStateException si el dato es {@code null}
     */
    private void comprobarQueExiste(Object dato, String nombre) {
        if (dato == null) {
            throw new IllegalStateException("Al pedido " + id + " le falta " + nombre);
        }
    }

    /**
     * Comprueba que ninguna línea sea {@code null} ni tenga una cantidad o un precio no válidos.
     *
     * @throws IllegalStateException indicando la posición de la primera línea incorrecta
     */
    private void comprobarLineas() {
        for (int i = 0; i < lineas.size(); i++) {
            LineaPedido linea = lineas.get(i);
            if (linea == null || !linea.tieneDatosValidos()) {
                throw new IllegalStateException("La línea " + (i + 1) + " del pedido " + id
                        + " está vacía o tiene una cantidad o un precio no válidos");
            }
        }
    }

    /**
     * @return el id del pedido (0 si todavía no está guardado)
     */
    public long getId() {
        return id;
    }

    /**
     * Pone el id que genera MySQL al guardar el pedido. Solo se puede poner una vez.
     *
     * @param id id generado por la base de datos
     * @throws IllegalStateException si el pedido ya tenía id
     */
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("El pedido ya tiene el id " + this.id);
        }
        this.id = id;
    }

    /**
     * @return una copia de la fecha: quien la recibe no puede cambiar la fecha del pedido
     */
    public Date getFecha() {
        // Copia: quien la recibe no puede cambiar la fecha del pedido
        return new Date(fecha.getTime());
    }

    /**
     * @return el estado actual del pedido
     */
    public EstadoPedido getEstado() {
        return estado;
    }

    /**
     * @return la suma de los subtotales de sus líneas
     */
    public BigDecimal getPrecioTotal() {
        return precioTotal;
    }

    /**
     * @return una copia inmutable de las líneas, en el orden en que se añadieron
     */
    public List<LineaPedido> getLineas() {
        return List.copyOf(lineas);
    }

    /**
     * @return el método de pago, o {@code null} si todavía no se ha pagado
     */
    public Pagable getPagable() {
        return pagable;
    }

    /**
     * @return el cliente que hizo el pedido
     */
    public Cliente getCliente() {
        return cliente;
    }


    /**
     * @return texto con el id, fecha, total, estado y número de líneas
     */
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


