package org.pizzeria.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.pizzeria.exception.ClienteNoEncontradoException;
import org.pizzeria.exception.ClienteYaExisteException;
import org.pizzeria.exception.IngredienteYaExisteException;
import org.pizzeria.exception.LineaPedidoNoEncontradaException;
import org.pizzeria.exception.PedidoNoEncontradoException;
import org.pizzeria.exception.ProductoNoEncontradoException;
import org.pizzeria.exception.ProductoYaExisteException;
import org.pizzeria.model.product.Bebida;
import org.pizzeria.model.Cliente;
import org.pizzeria.model.pedido.EstadoPedido;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.pedido.LineaPedido;
import org.pizzeria.model.PagoConTarjeta;
import org.pizzeria.model.PagoEnEfectivo;
import org.pizzeria.model.pedido.Pedido;
import org.pizzeria.model.product.Pasta;
import org.pizzeria.model.product.Pizza;
import org.pizzeria.model.product.Size;
import org.pizzeria.controller.dao.impl.JdbcPedidoDao;
import org.pizzeria.utils.EsquemaBaseDatos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@code PedidoController}: el carrito (añadir y quitar líneas), pagar, cancelar, entregar,
 * borrar, búsquedas, las transacciones del DAO y la importación/exportación en JSON.
 * <p>
 * Necesita MySQL en marcha con el esquema {@code pizzeria-jdbc} (ver {@code DatabaseConf}).
 * Antes de cada test se borran y se vuelven a crear las tablas, así cada test empieza desde cero.
 * Cada clase {@code @Nested} agrupa los tests de un método; el {@code @DisplayName} de cada test
 * explica qué comprueba.
 */
class PedidoControllerTest {

    private ClienteController clienteController;
    private ProductoController productoController;
    private PedidoController pedidoController;
    private Cliente cliente;   // Ana: finaliza o cancela su pedido pendiente
    private long clienteId;
    private long margaritaId;   // 8.50 € pequeña, 12.00 € grande
    private long aguaId;        // 1.50 €, solo pequeña
    private Ingrediente tomate;

    @BeforeEach
    void setUp() throws ClienteYaExisteException, IngredienteYaExisteException, ProductoYaExisteException, SQLException {
        // Los clientes, los ingredientes y los productos ya se guardan en MySQL: cada test empieza con las tablas vacias
        EsquemaBaseDatos.borrarYCrearTablas();
        clienteController = new ClienteController();
        productoController = new ProductoController();
        pedidoController = new PedidoController(clienteController, productoController);

        // Los productos de prueba los crea el test. Sus ingredientes se guardan antes: los pide la clave foranea
        IngredienteController ingredienteController = new IngredienteController();
        tomate = ingredienteController.agregar(new Ingrediente(0, "Tomate", 100));
        Ingrediente mozzarella = ingredienteController.agregar(new Ingrediente(0, "Mozzarella", 100));
        margaritaId = productoController.agregarProducto(new Pizza(0, "Margarita",
                Map.of(Size.PEQUENYA, new BigDecimal("8.50"), Size.GRANDE, new BigDecimal("12.00")),
                List.of(tomate, mozzarella))).getId();
        aguaId = productoController.agregarProducto(
                new Bebida(0, "Agua 50cl", Map.of(Size.PEQUENYA, new BigDecimal("1.50")))).getId();

        cliente = clienteController.registrar(new Cliente(0, "12345678A", "Ana García",
                "Calle Falsa 123", "600111222", "ana@test.com", "password123"));
        clienteId = cliente.getId();
    }

    /**
     * Pagable de prueba que solo registra la última cantidad cobrada,
     * para poder comprobar que finalizarPedido() llega a invocar el cobro real.
     * Pagable es sealed (solo tarjeta o efectivo): hereda de PagoConTarjeta y MySQL lo guarda como TARJETA.
     */
    private static class PagableFalso extends PagoConTarjeta {
        BigDecimal cantidadCobrada;

        @Override
        public void pagar(BigDecimal cantidad) {
            this.cantidadCobrada = cantidad;
        }
    }

    @Nested
    @DisplayName("addLineaPedido()")
    class AddLineaPedido {

        @Test
        @DisplayName("sin pedido pendiente crea un pedido nuevo en estado PENDIENTE asociado al cliente")
        void creaPedidoNuevoSiNoHayPendiente() throws Exception {
            assertTrue(pedidoController.listarTodos().isEmpty());

            LineaPedido linea = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA);
            Pedido pedido = linea.getPedido();

            assertEquals(1, pedidoController.listarTodos().size());
            assertEquals(clienteId, pedido.getCliente().getId());
            assertEquals(EstadoPedido.PENDIENTE, pedido.getEstado());
            assertEquals(1, pedido.getLineas().size());
            assertEquals(2, linea.getCantidad());
            assertEquals(new BigDecimal("17.00"), pedido.getPrecioTotal());
        }

        @Test
        @DisplayName("el pedido y sus líneas quedan guardados en MySQL, con su cliente, tamaño y precio")
        void pedidoYLineasQuedanGuardados() throws Exception {
            LineaPedido primera = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.GRANDE); // 12.00 € x2
            LineaPedido segunda = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA);    // 1.50 €

            Pedido leido = pedidoController.buscarPorId(primera.getPedido().getId());

            assertEquals(EstadoPedido.PENDIENTE, leido.getEstado());
            assertEquals("Ana García", leido.getCliente().getNombre());
            assertEquals(primera.getPedido().getFecha(), leido.getFecha());
            assertEquals(new BigDecimal("25.50"), leido.getPrecioTotal());
            assertEquals(List.of(primera.getId(), segunda.getId()),
                    leido.getLineas().stream().map(LineaPedido::getId).toList());
            LineaPedido margaritas = leido.getLineas().get(0);
            assertEquals("Margarita", margaritas.getProducto().getNombre());
            assertEquals(Optional.of(Size.GRANDE), margaritas.getSize());
            assertEquals(new BigDecimal("12.00"), margaritas.getPrecioUnitario());
            assertSame(leido, margaritas.getPedido());
        }

        @Test
        @DisplayName("la línea guarda el tamaño elegido, su precio y su subtotal")
        void lineaGuardaTamanyoYPrecioElegidos() throws Exception {
            LineaPedido linea = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.GRANDE);

            assertEquals(Optional.of(Size.GRANDE), linea.getSize());
            assertEquals(new BigDecimal("12.00"), linea.getPrecioUnitario());
            assertEquals(new BigDecimal("24.00"), linea.getSubtotal());
        }

        @Test
        @DisplayName("las listas que devuelven getLineas() y listarPorCliente() no se pueden modificar desde fuera")
        void listasDevueltasSonInmutables() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();

            assertThrows(UnsupportedOperationException.class, () -> pedido.getLineas().clear());
            assertThrows(UnsupportedOperationException.class, () -> pedidoController.listarPorCliente(clienteId).clear());
        }

        @Test
        @DisplayName("la fecha que devuelve el pedido es una copia: cambiarla no cambia el pedido")
        void fechaNoSeModificaDesdeFuera() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            long fechaOriginal = pedido.getFecha().getTime();

            pedido.getFecha().setTime(0);

            assertEquals(fechaOriginal, pedido.getFecha().getTime());
        }

        @Test
        @DisplayName("con pedido pendiente añade la línea a ese mismo pedido, sin crear otro")
        void reutilizaPedidoPendiente() throws Exception {
            Pedido primero = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            Pedido segundo = pedidoController.addLineaPedido(clienteId, aguaId, 2, Size.PEQUENYA).getPedido();

            assertEquals(primero.getId(), segundo.getId());
            assertEquals(1, pedidoController.listarTodos().size());
            assertEquals(2, pedidoController.buscarPorId(primero.getId()).getLineas().size());
        }

        @Test
        @DisplayName("varias líneas se acumulan en el precio total")
        void variasLineasAcumulanPrecioTotal() throws Exception {
            pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);                     // 8.50 €
            Pedido pedido = pedidoController.addLineaPedido(clienteId, aguaId, 2, Size.PEQUENYA).getPedido(); // 1.50 € x2

            assertEquals(new BigDecimal("11.50"), pedido.getPrecioTotal());
        }

        @Test
        @DisplayName("el total guarda el precio de cada momento: si después cambia el precio del producto, lo ya añadido no cambia")
        void totalCongelaElPrecioDelProducto() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA).getPedido(); // 8.50 € x2
            productoController.actualizarProducto(new Pizza(margaritaId, "Margarita",
                    Map.of(Size.PEQUENYA, new BigDecimal("20.00")), List.of(tomate)));

            assertEquals(new BigDecimal("17.00"), pedidoController.buscarPorId(pedido.getId()).getPrecioTotal());

            pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);                     // ya a 20.00 €
            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertEquals(new BigDecimal("37.00"), leido.getPrecioTotal());
            assertEquals(new BigDecimal("8.50"), leido.getLineas().get(0).getPrecioUnitario());
        }

        @Test
        @DisplayName("suma al total el precio del tamaño elegido")
        void sumaElPrecioDelTamanyoElegido() throws Exception {
            pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);                     // 8.50 €
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.GRANDE).getPedido(); // 12.00 € x2

            assertEquals(new BigDecimal("32.50"), pedido.getPrecioTotal());
            assertEquals(2, pedido.getLineas().size());
        }

        @Test
        @DisplayName("rechaza un tamaño que el producto no tiene, o ningún tamaño, y no deja un pedido vacío")
        void rechazaTamanyoNoValido() throws Exception {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.GRANDE));
            assertEquals("Bebida Agua 50cl no se vende en tamaño GRANDE", error.getMessage());
            assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.addLineaPedido(clienteId, margaritaId, 1, null));
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("un tamaño no válido no cambia el pedido pendiente que ya había")
        void tamanyoNoValidoNoCambiaElPedido() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido(); // 8.50 €

            assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.GRANDE));

            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertEquals(1, leido.getLineas().size());
            assertEquals(new BigDecimal("8.50"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("una pasta se pide sin tamaño y cuesta su precio único")
        void pastaSinTamanyo() throws Exception {
            long arrabbiataId = productoController.agregarProducto(
                    new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate))).getId();

            LineaPedido linea = pedidoController.addLineaPedido(clienteId, arrabbiataId, 2, null);

            assertTrue(linea.getSize().isEmpty());
            assertEquals(new BigDecimal("18.00"), linea.getPedido().getPrecioTotal());
        }

        @Test
        @DisplayName("una pasta pedida con tamaño se rechaza y no crea pedido")
        void pastaConTamanyoSeRechaza() throws Exception {
            long arrabbiataId = productoController.agregarProducto(
                    new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate))).getId();

            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.addLineaPedido(clienteId, arrabbiataId, 2, Size.GRANDE));

            assertEquals("Pasta Arrabbiata no se vende por tamaños", error.getMessage());
            assertTrue(pedidoController.listarPorCliente(clienteId).isEmpty());
        }

        @Test
        @DisplayName("si el pedido anterior ya está pagado (FINALIZADO) se crea un pedido nuevo")
        void creaPedidoNuevoTrasPagarElAnterior() throws Exception {
            Pedido primero = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            pedidoController.finalizarPedido(cliente, new PagableFalso());

            Pedido segundo = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido();

            assertNotSame(primero, segundo);
            assertEquals(2, segundo.getId());
            assertEquals(EstadoPedido.PENDIENTE, segundo.getEstado());
            assertEquals(1, segundo.getLineas().size());
            assertEquals(2, pedidoController.listarPorCliente(clienteId).size());
        }

        @Test
        @DisplayName("cada cliente tiene su propio pedido pendiente")
        void pedidosPendientesIndependientesPorCliente() throws Exception {
            Cliente otro = clienteController.registrar(new Cliente(0, "87654321B", "Carlos Ruiz",
                    "Calle Otra 456", "600333444", "carlos@test.com", "password456"));

            Pedido deAna = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            Pedido deCarlos = pedidoController.addLineaPedido(otro.getId(), aguaId, 1, Size.PEQUENYA).getPedido();

            assertNotSame(deAna, deCarlos);
            assertEquals(1, deAna.getId());
            assertEquals(2, deCarlos.getId());
            assertEquals(2, pedidoController.listarTodos().size());
        }

        @Test
        @DisplayName("lanza ClienteNoEncontradoException si el cliente no existe")
        void rechazaClienteInexistente() {
            assertThrows(ClienteNoEncontradoException.class,
                    () -> pedidoController.addLineaPedido(999, margaritaId, 1, Size.PEQUENYA));
        }

        @Test
        @DisplayName("lanza ProductoNoEncontradoException si el producto no existe y no deja un pedido vacío")
        void rechazaProductoInexistente() throws Exception {
            assertThrows(ProductoNoEncontradoException.class,
                    () -> pedidoController.addLineaPedido(clienteId, 999, 1, Size.PEQUENYA));
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si la cantidad no es positiva")
        void rechazaCantidadNoPositiva() throws Exception {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.addLineaPedido(clienteId, margaritaId, 0, Size.PEQUENYA));
            assertEquals("La cantidad debe ser mayor que 0", error.getMessage());
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("una línea de pedido no se puede crear con cantidad 0 o negativa")
        void lineaConCantidadNoPositivaSeRechaza() {
            Bebida agua = new Bebida(0, "Agua", Map.of(Size.PEQUENYA, new BigDecimal("1.50")));

            assertThrows(IllegalArgumentException.class, () -> new LineaPedido(1, 0, agua, Size.PEQUENYA));
            assertThrows(IllegalArgumentException.class, () -> new LineaPedido(1, -5, agua, Size.PEQUENYA));
        }

        @Test
        @DisplayName("no se puede añadir una línea null a un pedido")
        void rechazaLineaNull() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();

            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> pedido.agregarLinea(null));
            assertEquals("La línea de pedido no puede ser null", error.getMessage());
        }

        @Test
        @DisplayName("un pedido no se puede crear sin cliente")
        void pedidoSinClienteSeRechaza() {
            NullPointerException error = assertThrows(NullPointerException.class, () -> new Pedido(1, new Date(), null));
            assertEquals("El cliente no puede ser null", error.getMessage());
        }
    }

    @Nested
    @DisplayName("quitarLineaPedido()")
    class QuitarLineaPedido {

        @Test
        @DisplayName("quita la línea del pedido y resta su subtotal del total")
        void quitaLaLineaYRestaSuSubtotal() throws Exception {
            LineaPedido margaritas = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA); // 8.50 € x2
            Pedido pedido = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido();  // 1.50 €

            pedidoController.quitarLineaPedido(pedido.getId(), margaritas.getId());

            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertEquals(1, leido.getLineas().size());
            assertEquals("Agua 50cl", leido.getLineas().get(0).getProducto().getNombre());
            assertEquals(new BigDecimal("1.50"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("la línea quitada deja de apuntar a su pedido")
        void lineaQuitadaSeDesenlaza() throws Exception {
            Pedido pedido = new Pedido(0, new Date(), clienteController.buscarPorId(clienteId));
            LineaPedido linea = new LineaPedido(0, 1, productoController.buscarPorId(aguaId), Size.PEQUENYA);
            pedido.agregarLinea(linea);

            pedido.quitarLinea(linea);

            assertNull(linea.getPedido());
            assertEquals(0, pedido.getPrecioTotal().signum());
        }

        @Test
        @DisplayName("quitar la última línea deja el pedido pendiente y vacío, y la siguiente línea va a ese mismo pedido")
        void quitarLaUltimaLineaDejaElPedidoVacio() throws Exception {
            LineaPedido linea = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);
            Pedido pedido = linea.getPedido();

            pedidoController.quitarLineaPedido(pedido.getId(), linea.getId());

            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertTrue(leido.getLineas().isEmpty());
            assertEquals(0, leido.getPrecioTotal().signum());
            assertEquals(EstadoPedido.PENDIENTE, leido.getEstado());
            assertEquals(pedido.getId(), pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId());
        }

        @Test
        @DisplayName("lanza LineaPedidoNoEncontradaException si el pedido no tiene esa línea, y el pedido no cambia")
        void rechazaLineaInexistente() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();

            LineaPedidoNoEncontradaException error = assertThrows(LineaPedidoNoEncontradaException.class,
                    () -> pedidoController.quitarLineaPedido(pedido.getId(), 999));

            assertEquals("El pedido " + pedido.getId() + " no tiene ninguna línea con id 999", error.getMessage());
            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertEquals(1, leido.getLineas().size());
            assertEquals(new BigDecimal("8.50"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si el pedido no existe")
        void rechazaPedidoInexistente() {
            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.quitarLineaPedido(999, 1));
        }

        @Test
        @DisplayName("un pedido ya pagado no deja quitar líneas ni cambia su total")
        void pedidoPagadoNoDejaQuitarLineas() throws Exception {
            LineaPedido linea = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);
            Pedido pedido = linea.getPedido();
            pedidoController.finalizarPedido(cliente, new PagableFalso());

            assertThrows(IllegalStateException.class, () -> pedidoController.quitarLineaPedido(pedido.getId(), linea.getId()));
            Pedido leido = pedidoController.buscarPorId(pedido.getId());
            assertEquals(1, leido.getLineas().size());
            assertEquals(new BigDecimal("8.50"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("un pedido no deja quitar una línea null ni una línea de otro pedido")
        void rechazaLineaNullYLineaDeOtroPedido() throws Exception {
            Cliente otro = clienteController.registrar(new Cliente(0, "87654321B", "Carlos Ruiz",
                    "Calle Otra 456", "600333444", "carlos@test.com", "password456"));
            Pedido deAna = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            LineaPedido deCarlos = pedidoController.addLineaPedido(otro.getId(), aguaId, 1, Size.PEQUENYA);

            IllegalArgumentException errorNull = assertThrows(IllegalArgumentException.class, () -> deAna.quitarLinea(null));
            IllegalArgumentException errorAjena = assertThrows(IllegalArgumentException.class, () -> deAna.quitarLinea(deCarlos));

            assertEquals("La línea de pedido no puede ser null", errorNull.getMessage());
            assertEquals("La línea " + deCarlos.getId() + " no es del pedido " + deAna.getId(), errorAjena.getMessage());
            assertEquals(new BigDecimal("8.50"), deAna.getPrecioTotal());
            assertEquals(deCarlos.getPedido().getId(), pedidoController.listarPorCliente(otro.getId()).get(0).getId());
        }
    }

    @Nested
    @DisplayName("finalizarPedido()")
    class FinalizarPedido {

        @Test
        @DisplayName("cobra el importe total del pedido a través del método de pago")
        void pagaElImporteTotal() throws Exception {
            pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA); // 17.0€

            PagableFalso pagable = new PagableFalso();
            pedidoController.finalizarPedido(cliente, pagable);

            assertEquals(new BigDecimal("17.00"), pagable.cantidadCobrada);
        }

        @Test
        @DisplayName("tras pagar, el pedido pasa a FINALIZADO")
        void pedidoPagadoQuedaFinalizado() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();

            pedidoController.finalizarPedido(cliente, new PagableFalso());

            assertEquals(EstadoPedido.FINALIZADO, pedidoController.buscarPorId(pedido.getId()).getEstado());
        }

        @Test
        @DisplayName("finaliza solo el pedido pendiente de ese cliente: el de otro cliente sigue PENDIENTE")
        void finalizaSoloElPedidoDeEseCliente() throws Exception {
            Cliente otro = clienteController.registrar(new Cliente(0, "87654321B", "Carlos Ruiz",
                    "Calle Otra 456", "600333444", "carlos@test.com", "password456"));
            long deAna = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            long deCarlos = pedidoController.addLineaPedido(otro.getId(), aguaId, 1, Size.PEQUENYA).getPedido().getId();

            pedidoController.finalizarPedido(cliente, new PagableFalso());

            assertEquals(EstadoPedido.FINALIZADO, pedidoController.buscarPorId(deAna).getEstado());
            assertEquals(EstadoPedido.PENDIENTE, pedidoController.buscarPorId(deCarlos).getEstado());
        }

        @Test
        @DisplayName("el método de pago queda guardado en MySQL: con tarjeta o en efectivo")
        void metodoDePagoQuedaGuardado() throws Exception {
            long conTarjeta = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagoConTarjeta());
            long enEfectivo = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagoEnEfectivo());

            assertInstanceOf(PagoConTarjeta.class, pedidoController.buscarPorId(conTarjeta).getPagable());
            assertInstanceOf(PagoEnEfectivo.class, pedidoController.buscarPorId(enEfectivo).getPagable());
        }

        @Test
        @DisplayName("un pago que hereda de PagoConTarjeta cobra y queda guardado como TARJETA, con el pedido FINALIZADO")
        void subclaseDeTarjetaSeGuardaComoTarjeta() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA).getPedido().getId();
            PagableFalso pagable = new PagableFalso();

            pedidoController.finalizarPedido(cliente, pagable);

            Pedido leido = pedidoController.buscarPorId(pedidoId);
            assertEquals(new BigDecimal("17.00"), pagable.cantidadCobrada);
            assertEquals(EstadoPedido.FINALIZADO, leido.getEstado());
            assertInstanceOf(PagoConTarjeta.class, leido.getPagable());
        }

        @Test
        @DisplayName("un pedido sin pagar no tiene método de pago (NULL en MySQL)")
        void pedidoSinPagarNoTieneMetodoDePago() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();

            assertNull(pedidoController.buscarPorId(pedidoId).getPagable());
        }

        @Test
        @DisplayName("pagar el pedido directamente por segunda vez lanza IllegalStateException y no vuelve a cobrar")
        void pagarDirectamenteDosVecesNoCobraDosVeces() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            PagableFalso pagable = new PagableFalso();
            pedido.pagar(pagable);
            pagable.cantidadCobrada = null;

            assertThrows(IllegalStateException.class, () -> pedido.pagar(pagable));
            assertNull(pagable.cantidadCobrada);
        }

        @Test
        @DisplayName("un pedido ya pagado no admite más líneas")
        void pedidoPagadoNoAdmiteLineas() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            Pedido pagado = pedidoController.buscarPorId(pedidoId);
            LineaPedido extra = new LineaPedido(99, 1, new Bebida(0, "Cola", Map.of(Size.PEQUENYA, new BigDecimal("2.00"))), Size.PEQUENYA);

            assertThrows(IllegalStateException.class, () -> pagado.agregarLinea(extra));
            assertEquals(1, pagado.getLineas().size());
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el método de pago es null")
        void rechazaMetodoPagoNull() throws Exception {
            pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);

            assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.finalizarPedido(cliente, null));
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el cliente es null")
        void rechazaClienteNull() {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> pedidoController.finalizarPedido(null, new PagableFalso()));

            assertEquals("El cliente no puede ser null", error.getMessage());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si el cliente no tiene ningún pedido pendiente")
        void rechazaClienteSinPedidoPendiente() {
            PedidoNoEncontradoException error = assertThrows(PedidoNoEncontradoException.class,
                    () -> pedidoController.finalizarPedido(cliente, new PagableFalso()));

            assertEquals("El cliente ana@test.com no tiene ningún pedido pendiente", error.getMessage());
        }

        @Test
        @DisplayName("pagar con tarjeta o en efectivo exige una cantidad mayor que 0")
        void metodosDePagoRechazanCantidadNoPositiva() {
            IllegalArgumentException tarjeta = assertThrows(IllegalArgumentException.class,
                    () -> new PagoConTarjeta().pagar(BigDecimal.ZERO));
            IllegalArgumentException efectivo = assertThrows(IllegalArgumentException.class,
                    () -> new PagoEnEfectivo().pagar(new BigDecimal("-1")));

            assertEquals("La cantidad a pagar debe ser mayor que 0", tarjeta.getMessage());
            assertEquals("La cantidad a pagar debe ser mayor que 0", efectivo.getMessage());
        }
    }

    @Nested
    @DisplayName("cancelarPedido()")
    class CancelarPedido {

        @Test
        @DisplayName("un pedido pendiente pasa a CANCELADO")
        void pedidoPendienteQuedaCancelado() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();

            pedidoController.cancelarPedido(cliente);

            assertEquals(EstadoPedido.CANCELADO, pedidoController.buscarPorId(pedido.getId()).getEstado());
        }

        @Test
        @DisplayName("un pedido cancelado no admite más líneas ni se puede pagar, y no se cobra nada")
        void pedidoCanceladoNoAdmiteLineasNiPago() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.cancelarPedido(cliente);
            Pedido cancelado = pedidoController.buscarPorId(pedidoId);
            PagableFalso pagable = new PagableFalso();

            assertThrows(IllegalStateException.class,
                    () -> cancelado.agregarLinea(new LineaPedido(99, 1, new Bebida(0, "Cola",
                            Map.of(Size.PEQUENYA, new BigDecimal("2.00"))), Size.PEQUENYA)));
            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.finalizarPedido(cliente, pagable));
            assertNull(pagable.cantidadCobrada);
        }

        @Test
        @DisplayName("tras cancelar, la siguiente línea del cliente abre un pedido nuevo")
        void trasCancelarSeCreaPedidoNuevo() throws Exception {
            Pedido cancelado = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            pedidoController.cancelarPedido(cliente);

            Pedido nuevo = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido();

            assertNotSame(cancelado, nuevo);
            assertEquals(EstadoPedido.PENDIENTE, nuevo.getEstado());
        }

        @Test
        @DisplayName("un pedido ya pagado no se cancela: deja de estar pendiente y sigue FINALIZADO")
        void rechazaCancelarPedidoPagado() throws Exception {
            Pedido pedido = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            pedidoController.finalizarPedido(cliente, new PagableFalso());

            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.cancelarPedido(cliente));
            assertEquals(EstadoPedido.FINALIZADO, pedidoController.buscarPorId(pedido.getId()).getEstado());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si el cliente no tiene ningún pedido pendiente")
        void rechazaClienteSinPedidoPendiente() {
            PedidoNoEncontradoException error = assertThrows(PedidoNoEncontradoException.class,
                    () -> pedidoController.cancelarPedido(cliente));

            assertEquals("El cliente ana@test.com no tiene ningún pedido pendiente", error.getMessage());
        }
    }

    @Nested
    @DisplayName("entregarPedido()")
    class EntregarPedido {

        @Test
        @DisplayName("un pedido pagado pasa a ENTREGADO")
        void pedidoPagadoQuedaEntregado() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());

            pedidoController.entregarPedido(pedidoId);

            assertEquals(EstadoPedido.ENTREGADO, pedidoController.buscarPorId(pedidoId).getEstado());
        }

        @Test
        @DisplayName("un pedido sin pagar no se entrega y sigue PENDIENTE")
        void pedidoSinPagarNoSeEntrega() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();

            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> pedidoController.entregarPedido(pedidoId));

            assertEquals("El pedido " + pedidoId + " está PENDIENTE: solo se entrega un pedido pagado", error.getMessage());
            assertEquals(EstadoPedido.PENDIENTE, pedidoController.buscarPorId(pedidoId).getEstado());
        }

        @Test
        @DisplayName("un pedido cancelado o ya entregado no se vuelve a entregar")
        void canceladoOEntregadoNoSeEntregan() throws Exception {
            long cancelado = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.cancelarPedido(cliente);
            long entregado = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            pedidoController.entregarPedido(entregado);

            assertThrows(IllegalStateException.class, () -> pedidoController.entregarPedido(cancelado));
            assertThrows(IllegalStateException.class, () -> pedidoController.entregarPedido(entregado));
            assertEquals(EstadoPedido.CANCELADO, pedidoController.buscarPorId(cancelado).getEstado());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si el pedido no existe")
        void rechazaPedidoInexistente() {
            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.entregarPedido(999));
        }
    }

    @Nested
    @DisplayName("eliminarPedido()")
    class EliminarPedido {

        @Test
        @DisplayName("borra un pedido pendiente junto con sus líneas")
        void borraPedidoPendienteConSusLineas() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA);

            pedidoController.eliminarPedido(pedidoId);

            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.buscarPorId(pedidoId));
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("borra un pedido cancelado")
        void borraPedidoCancelado() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.cancelarPedido(cliente);

            pedidoController.eliminarPedido(pedidoId);

            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("un pedido pagado o entregado no se borra")
        void pedidoPagadoOEntregadoNoSeBorra() throws Exception {
            long pagado = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            long entregado = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            pedidoController.entregarPedido(entregado);

            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> pedidoController.eliminarPedido(pagado));
            assertThrows(IllegalStateException.class, () -> pedidoController.eliminarPedido(entregado));

            assertEquals("El pedido " + pagado + " está FINALIZADO: un pedido pagado o entregado no se borra", error.getMessage());
            assertEquals(2, pedidoController.listarTodos().size());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si el pedido no existe")
        void rechazaPedidoInexistente() {
            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.eliminarPedido(999));
        }
    }

    @Nested
    @DisplayName("buscarPorId()")
    class BuscarPorId {

        @Test
        @DisplayName("encuentra un pedido existente")
        void encuentraPedidoExistente() throws Exception {
            Pedido creado = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido();
            Pedido encontrado = pedidoController.buscarPorId(creado.getId());

            assertEquals(creado.getId(), encontrado.getId());
            assertEquals(creado.getPrecioTotal(), encontrado.getPrecioTotal());
            assertEquals(creado.getCliente(), encontrado.getCliente());
        }

        @Test
        @DisplayName("lanza PedidoNoEncontradoException si no existe")
        void lanzaExcepcionSiNoExiste() {
            PedidoNoEncontradoException error = assertThrows(PedidoNoEncontradoException.class,
                    () -> pedidoController.buscarPorId(999));
            assertEquals("No existe ningún pedido con id 999", error.getMessage());
        }
    }

    @Nested
    @DisplayName("listarPorCliente() y listarTodos()")
    class Listados {

        @Test
        @DisplayName("listarPorCliente devuelve solo los pedidos de ese cliente")
        void listarPorClienteDevuelveSusPedidos() throws Exception {
            Cliente otro = clienteController.registrar(new Cliente(0, "87654321B", "Carlos Ruiz",
                    "Calle Otra 456", "600333444", "carlos@test.com", "password456"));

            pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA);
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA);   // segundo pedido de Ana
            pedidoController.addLineaPedido(otro.getId(), aguaId, 1, Size.PEQUENYA); // pedido de Carlos

            List<Pedido> pedidos = pedidoController.listarPorCliente(clienteId);

            assertEquals(2, pedidos.size());
            assertTrue(pedidos.stream().allMatch(p -> p.getCliente().getId() == clienteId));
        }

        @Test
        @DisplayName("listarPorCliente lanza ClienteNoEncontradoException si el cliente no existe")
        void listarPorClienteRechazaClienteInexistente() {
            assertThrows(ClienteNoEncontradoException.class,
                    () -> pedidoController.listarPorCliente(999));
        }

        @Test
        @DisplayName("listarPorEstado devuelve solo los pedidos en ese estado")
        void listarPorEstadoDevuelveLosDeEseEstado() throws Exception {
            long pagado = pedidoController.addLineaPedido(clienteId, margaritaId, 1, Size.PEQUENYA).getPedido().getId();
            pedidoController.finalizarPedido(cliente, new PagableFalso());
            long pendiente = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();

            assertEquals(List.of(pagado), pedidoController.listarPorEstado(EstadoPedido.FINALIZADO).stream().map(Pedido::getId).toList());
            assertEquals(List.of(pendiente), pedidoController.listarPorEstado(EstadoPedido.PENDIENTE).stream().map(Pedido::getId).toList());
            assertTrue(pedidoController.listarPorEstado(EstadoPedido.ENTREGADO).isEmpty());
        }

        @Test
        @DisplayName("listarLineas devuelve las líneas del pedido en orden, y falla si el pedido no existe")
        void listarLineasDelPedido() throws Exception {
            LineaPedido primera = pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA);
            LineaPedido segunda = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA);

            List<LineaPedido> lineas = pedidoController.listarLineas(primera.getPedido().getId());

            assertEquals(List.of(primera.getId(), segunda.getId()), lineas.stream().map(LineaPedido::getId).toList());
            assertEquals(2, lineas.get(0).getCantidad());
            assertThrows(PedidoNoEncontradoException.class, () -> pedidoController.listarLineas(999));
        }
    }

    @Nested
    @DisplayName("transacciones de JdbcPedidoDao: si algo falla a mitad, no queda nada a medias")
    class TransaccionesDelDao {

        private final JdbcPedidoDao pedidoDao = JdbcPedidoDao.getInstance();

        @Test
        @DisplayName("save: si una línea falla (producto que no existe), tampoco se guarda el pedido")
        void saveDeshaceElPedidoSiFallaUnaLinea() throws Exception {
            Pedido pedido = new Pedido(0, new Date(), clienteController.buscarPorId(clienteId));
            pedido.agregarLinea(new LineaPedido(0, 1, productoController.buscarPorId(aguaId), Size.PEQUENYA));
            pedido.agregarLinea(new LineaPedido(0, 1,
                    new Bebida(999, "Fantasma", Map.of(Size.PEQUENYA, new BigDecimal("1.00"))), Size.PEQUENYA));

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> pedidoDao.save(pedido));

            assertEquals(0, pedido.getId());
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("addLinea: si el total nuevo no se puede guardar, tampoco queda la línea")
        void addLineaDeshaceLaLineaSiFallaElTotal() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();
            // Un total negativo lo rechaza el CHECK de MySQL al actualizarlo, despues de insertar la linea
            Pedido conTotalImposible = new Pedido(pedidoId, new Date(), clienteController.buscarPorId(clienteId),
                    EstadoPedido.PENDIENTE, new BigDecimal("-100.00"), List.of(), null);
            LineaPedido linea = new LineaPedido(0, 1, productoController.buscarPorId(aguaId), Size.PEQUENYA);
            conTotalImposible.agregarLinea(linea);

            assertThrows(SQLException.class, () -> pedidoDao.addLinea(linea));

            Pedido leido = pedidoController.buscarPorId(pedidoId);
            assertEquals(1, leido.getLineas().size());
            assertEquals(new BigDecimal("1.50"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("addLinea: si el pedido de la línea aún no está guardado, guarda el pedido y la línea a la vez")
        void addLineaGuardaTambienElPedidoNuevo() throws Exception {
            Pedido nuevo = new Pedido(0, new Date(), clienteController.buscarPorId(clienteId));
            LineaPedido linea = new LineaPedido(0, 2, productoController.buscarPorId(aguaId), Size.PEQUENYA);
            nuevo.agregarLinea(linea);

            pedidoDao.addLinea(linea);

            Pedido leido = pedidoController.buscarPorId(nuevo.getId());
            assertEquals(List.of(linea.getId()), leido.getLineas().stream().map(LineaPedido::getId).toList());
            assertEquals(new BigDecimal("3.00"), leido.getPrecioTotal());
        }

        @Test
        @DisplayName("addLinea: con un pedido sin guardar, si la línea falla tampoco queda el pedido")
        void addLineaNoDejaElPedidoNuevoSiFallaLaLinea() throws Exception {
            Pedido nuevo = new Pedido(0, new Date(), clienteController.buscarPorId(clienteId));
            LineaPedido fantasma = new LineaPedido(0, 1,
                    new Bebida(999, "Fantasma", Map.of(Size.PEQUENYA, new BigDecimal("1.00"))), Size.PEQUENYA);
            nuevo.agregarLinea(fantasma);

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> pedidoDao.addLinea(fantasma));

            assertEquals(0, nuevo.getId());
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("addLinea: rechaza una línea null o que no está añadida a ningún pedido")
        void addLineaRechazaLineaNullOSinPedido() throws Exception {
            LineaPedido suelta = new LineaPedido(0, 1, productoController.buscarPorId(aguaId), Size.PEQUENYA);

            IllegalArgumentException errorNull = assertThrows(IllegalArgumentException.class, () -> pedidoDao.addLinea(null));
            IllegalArgumentException errorSuelta = assertThrows(IllegalArgumentException.class, () -> pedidoDao.addLinea(suelta));

            assertEquals("La línea de pedido no puede ser null", errorNull.getMessage());
            assertEquals("La línea tiene que estar añadida a un pedido antes de guardarla", errorSuelta.getMessage());
            assertTrue(pedidoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("removeLinea: si el total nuevo no se puede guardar, la línea no se borra")
        void removeLineaNoBorraLaLineaSiFallaElTotal() throws Exception {
            long pedidoId = pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido().getId();
            LineaPedido guardada = pedidoController.buscarPorId(pedidoId).getLineas().get(0);
            // 1.00 - 1.50 deja el total en negativo: el CHECK lo rechaza despues de borrar la linea
            Pedido conTotalImposible = new Pedido(pedidoId, new Date(), clienteController.buscarPorId(clienteId),
                    EstadoPedido.PENDIENTE, new BigDecimal("1.00"), List.of(guardada), null);
            conTotalImposible.quitarLinea(guardada);

            assertThrows(SQLException.class, () -> pedidoDao.removeLinea(conTotalImposible, guardada));

            Pedido leido = pedidoController.buscarPorId(pedidoId);
            assertEquals(1, leido.getLineas().size());
            assertEquals(new BigDecimal("1.50"), leido.getPrecioTotal());
        }
    }

    @Nested
    @DisplayName("importarPedidos() y exportarPedidos()")
    class PedidosGson {

        private Path fichero;

        @BeforeEach
        void crearFicheroTemporal() throws IOException {
            fichero = Files.createTempFile("pedidos", ".json");
        }

        @AfterEach
        void borrarFicheroTemporal() throws IOException {
            Files.deleteIfExists(fichero);
        }

        // Pedido de Ana con 2 margaritas (8.50 €) y 1 agua (1.50 €): 18.50 € en total
        private Pedido crearPedidoDeEjemplo() throws Exception {
            pedidoController.addLineaPedido(clienteId, margaritaId, 2, Size.PEQUENYA);
            return pedidoController.addLineaPedido(clienteId, aguaId, 1, Size.PEQUENYA).getPedido();
        }

        // Exporta el pedido de ejemplo y lo estropea a mano, como si alguien hubiera editado el JSON
        private void exportarYEstropear(Consumer<JsonObject> estropear) throws Exception {
            crearPedidoDeEjemplo();
            pedidoController.exportarPedidos(fichero);
            JsonArray raiz = JsonParser.parseString(Files.readString(fichero)).getAsJsonArray();
            estropear.accept(raiz.get(0).getAsJsonObject());
            Files.writeString(fichero, raiz.toString());
        }

        @Test
        @DisplayName("el JSON no contiene pagable, ni producto ni pedido dentro de las lineas")
        void jsonSinCamposExcluidos() throws Exception {
            crearPedidoDeEjemplo();
            pedidoController.finalizarPedido(cliente, new PagableFalso()); // pagado: aun asi, el Pagable no sale en el JSON
            pedidoController.exportarPedidos(fichero);

            JsonArray raiz = JsonParser.parseString(Files.readString(fichero)).getAsJsonArray();
            assertEquals(1, raiz.size());
            JsonObject pedido = raiz.get(0).getAsJsonObject();
            assertFalse(pedido.has("pagable"));
            assertTrue(pedido.has("cliente"));
            assertTrue(pedido.has("precioTotal"));
            for (JsonElement linea : pedido.get("lineas").getAsJsonArray()) {
                assertFalse(linea.getAsJsonObject().has("producto"));
                assertFalse(linea.getAsJsonObject().has("pedido"));
                assertTrue(linea.getAsJsonObject().has("cantidad"));
                assertTrue(linea.getAsJsonObject().has("precioUnitario"));
                assertTrue(linea.getAsJsonObject().has("size"));
            }
        }

        @Test
        @DisplayName("exportar e importar conserva el pedido, su cliente y sus lineas, sin añadirlo al controlador")
        void exportarEImportarConservaLosDatos() throws Exception {
            Pedido creado = crearPedidoDeEjemplo();
            pedidoController.exportarPedidos(fichero);

            List<Pedido> importados = pedidoController.importarPedidos(fichero);

            assertEquals(1, importados.size());
            Pedido pedido = importados.get(0);
            assertEquals(creado.getId(), pedido.getId());
            assertEquals(EstadoPedido.PENDIENTE, pedido.getEstado());
            assertNotNull(pedido.getFecha());
            assertEquals("Ana García", pedido.getCliente().getNombre());
            assertNull(pedido.getPagable());
            assertEquals(2, pedido.getLineas().size());
            assertEquals(2, pedido.getLineas().get(0).getCantidad());
            assertEquals(new BigDecimal("8.50"), pedido.getLineas().get(0).getPrecioUnitario());
            assertEquals(Optional.of(Size.PEQUENYA), pedido.getLineas().get(0).getSize());
            assertNull(pedido.getLineas().get(0).getProducto());
            assertSame(pedido, pedido.getLineas().get(0).getPedido());
            assertEquals(1, pedidoController.listarTodos().size());
        }

        @Test
        @DisplayName("un pedido importado conserva su precio total")
        void pedidoImportadoConservaSuTotal() throws Exception {
            crearPedidoDeEjemplo();
            pedidoController.exportarPedidos(fichero);

            Pedido pedido = pedidoController.importarPedidos(fichero).get(0);

            assertEquals(new BigDecimal("18.50"), pedido.getPrecioTotal()); // 2 x 8.50 + 1 x 1.50
        }

        @Test
        @DisplayName("lanza IOException si el fichero a importar no existe")
        void importarFicheroInexistente() throws IOException {
            Files.deleteIfExists(fichero);

            assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
        }

        @Test
        @DisplayName("lanza IOException si el fichero no tiene un formato JSON valido")
        void importarJsonInvalido() throws IOException {
            Files.writeString(fichero, "esto no es JSON [");

            assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
        }

        @Test
        @DisplayName("sin pedidos exporta una lista vacía")
        void exportarSinPedidos() throws Exception {
            pedidoController.exportarPedidos(fichero);

            assertTrue(pedidoController.importarPedidos(fichero).isEmpty());
        }

        @Test
        @DisplayName("lanza IOException si la lista contiene un pedido null y dice en qué posición está")
        void importarListaConPedidoNull() throws IOException {
            Files.writeString(fichero, "[null]");

            IOException error = assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
            assertTrue(error.getMessage().contains("posicion 1"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"fecha", "estado", "precioTotal", "cliente", "lineas"})
        @DisplayName("lanza IOException si a un pedido le falta un dato obligatorio")
        void importarPedidoIncompleto(String campo) throws Exception {
            exportarYEstropear(pedido -> pedido.remove(campo));

            IOException error = assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
            assertTrue(error.getMessage().contains("le falta"));
        }

        @Test
        @DisplayName("lanza IOException si una línea tiene cantidad 0")
        void importarPedidoConLineaDeCantidadCero() throws Exception {
            exportarYEstropear(pedido -> pedido.getAsJsonArray("lineas").get(0).getAsJsonObject().addProperty("cantidad", 0));

            IOException error = assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
            assertTrue(error.getMessage().contains("línea 1"));
        }

        @Test
        @DisplayName("lanza IOException si a una línea le falta el precio")
        void importarPedidoConLineaSinPrecio() throws Exception {
            exportarYEstropear(pedido -> pedido.getAsJsonArray("lineas").get(0).getAsJsonObject().remove("precioUnitario"));

            IOException error = assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
            assertTrue(error.getMessage().contains("línea 1"));
        }

        @Test
        @DisplayName("lanza IOException si una línea es null")
        void importarPedidoConLineaNull() throws Exception {
            exportarYEstropear(pedido -> pedido.getAsJsonArray("lineas").set(0, JsonNull.INSTANCE));

            IOException error = assertThrows(IOException.class, () -> pedidoController.importarPedidos(fichero));
            assertTrue(error.getMessage().contains("línea 1"));
        }
    }
}