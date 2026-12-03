package org.pizzeria.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.pizzeria.exception.ProductoEnUsoException;
import org.pizzeria.exception.ProductoNoEncontradoException;
import org.pizzeria.exception.ProductoYaExisteException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.pizzeria.model.Cliente;
import org.pizzeria.model.product.Bebida;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Pasta;
import org.pizzeria.model.product.Pizza;
import org.pizzeria.model.product.Producto;
import org.pizzeria.model.product.Size;
import org.pizzeria.utils.EsquemaBaseDatos;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@code ProductoController}: catálogo, alta, actualización y borrado de productos,
 * sus ingredientes, la importación/exportación (CSV y JSON) y la igualdad por id.
 * <p>
 * Necesita MySQL en marcha con el esquema {@code pizzeria-jdbc} (ver {@code DatabaseConf}).
 * Antes de cada test se borran y se vuelven a crear las tablas, así cada test empieza desde cero.
 * Cada clase {@code @Nested} agrupa los tests de un método; el {@code @DisplayName} de cada test
 * explica qué comprueba.
 */
class ProductoControllerTest {

    private ProductoController productoController;
    private IngredienteController ingredienteController;
    private Ingrediente tomate;
    private Ingrediente queso;

    @BeforeEach
    void setUp() throws Exception {
        // Los productos se guardan en MySQL: cada test empieza con las tablas vacias (y los ids otra vez desde 1).
        // Sus ingredientes tienen que estar guardados antes: si no, la clave foranea no deja guardar el producto
        EsquemaBaseDatos.borrarYCrearTablas();
        productoController = new ProductoController();
        ingredienteController = new IngredienteController();
        tomate = ingredienteController.agregar(new Ingrediente(0, "Tomate", 100));
        queso = ingredienteController.agregar(new Ingrediente(0, "Mozzarella", 50));
    }

    private Pizza margarita() {
        return new Pizza(0, "Margarita",
                Map.of(Size.MEDIANA, new BigDecimal("8.50"), Size.GRANDE, new BigDecimal("11.00")), List.of(tomate, queso));
    }

    private Producto bebida(String nombre, double precio) {
        return new Bebida(0, nombre, Map.of(Size.PEQUENYA, BigDecimal.valueOf(precio)));
    }

    @Nested
    @DisplayName("listarTodos()")
    class ListarCatalogo {

        @Test
        @DisplayName("el catálogo está vacío al crear el controlador")
        void catalogoInicialVacio() throws Exception {
            assertTrue(productoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("devuelve los productos agregados")
        void devuelveProductosAgregados() throws Exception {
            productoController.agregarProducto(bebida("Agua", 1.5));
            productoController.agregarProducto(bebida("Refresco", 2.0));

            assertEquals(2, productoController.listarTodos().size());
        }

        @Test
        @DisplayName("devuelve una lista inmutable (no se puede modificar desde fuera)")
        void listaEsInmutable() throws Exception {
            List<Producto> catalogo = productoController.listarTodos();
            assertThrows(UnsupportedOperationException.class,
                    () -> catalogo.add(bebida("Intrusa", 1.0)));
        }
    }

    @Nested
    @DisplayName("buscarPorId()")
    class BuscarPorId {

        @Test
        @DisplayName("encuentra un producto existente")
        void encuentraProductoExistente() throws Exception {
            Producto agregado = productoController.agregarProducto(bebida("Agua", 1.5));

            Producto encontrado = productoController.buscarPorId(agregado.getId());

            assertEquals("Agua", encontrado.getNombre());
        }

        @Test
        @DisplayName("lee de MySQL el tipo de cada producto y todos sus datos: tamaños, precio, vegano e ingredientes")
        void leeTodosLosDatosDeCadaTipo() throws Exception {
            long pizzaId = productoController.agregarProducto(margarita()).getId();
            Pasta arrabbiata = new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate));
            arrabbiata.setVegano(true);
            long pastaId = productoController.agregarProducto(arrabbiata).getId();
            long bebidaId = productoController.agregarProducto(bebida("Agua", 1.5)).getId();

            Pizza pizza = assertInstanceOf(Pizza.class, productoController.buscarPorId(pizzaId));
            Pasta pasta = assertInstanceOf(Pasta.class, productoController.buscarPorId(pastaId));
            Bebida agua = assertInstanceOf(Bebida.class, productoController.buscarPorId(bebidaId));

            assertEquals(Map.of(Size.MEDIANA, new BigDecimal("8.50"), Size.GRANDE, new BigDecimal("11.00")),
                    pizza.getConfiguraciones());
            assertEquals(List.of(tomate, queso), pizza.getIngredientes());
            assertEquals("Mozzarella", pizza.getIngredientes().get(1).getNombre());
            assertFalse(pizza.isVegano());
            assertEquals(new BigDecimal("9.00"), pasta.getPrecio());
            assertEquals(List.of(tomate), pasta.getIngredientes());
            assertTrue(pasta.isVegano());
            // DECIMAL(10, 2): MySQL lo devuelve siempre con dos decimales
            assertEquals(Map.of(Size.PEQUENYA, new BigDecimal("1.50")), agua.getConfiguraciones());
        }

        @Test
        @DisplayName("con varios tamaños e ingredientes (una fila por combinación) no repite ninguno ni mezcla productos")
        void noRepiteTamanyosNiIngredientes() throws Exception {
            Ingrediente albahaca = ingredienteController.agregar(new Ingrediente(0, "Albahaca", 20));
            Map<Size, BigDecimal> tresTamanyos = Map.of(Size.PEQUENYA, new BigDecimal("7.00"),
                    Size.MEDIANA, new BigDecimal("9.00"), Size.GRANDE, new BigDecimal("12.00"));
            long especialId = productoController.agregarProducto(
                    new Pizza(0, "Especial", tresTamanyos, List.of(queso, albahaca, tomate))).getId();
            productoController.agregarProducto(margarita());

            Pizza especial = assertInstanceOf(Pizza.class, productoController.buscarPorId(especialId));
            List<Producto> catalogo = productoController.listarTodos();

            assertEquals(tresTamanyos, especial.getConfiguraciones());
            // En el orden en que se guardaron, no por id ni por nombre
            assertEquals(List.of(queso, albahaca, tomate), especial.getIngredientes());
            assertEquals(2, catalogo.size());
            assertEquals(List.of(tomate, queso), assertInstanceOf(Pizza.class, catalogo.get(1)).getIngredientes());
        }

        @Test
        @DisplayName("lanza ProductoNoEncontradoException si el id no existe")
        void lanzaExcepcionSiNoExiste() {
            ProductoNoEncontradoException error = assertThrows(ProductoNoEncontradoException.class,
                    () -> productoController.buscarPorId(999));
            assertEquals("No existe ningún producto con id 999", error.getMessage());
        }
    }

    @Nested
    @DisplayName("agregarProducto()")
    class AgregarProducto {

        @Test
        @DisplayName("añade el producto al catálogo y le asigna un id autogenerado")
        void agregaProductoConIdAutogenerado() throws Exception {
            Producto agregado = productoController.agregarProducto(bebida("Cerveza sin alcohol", 2.20));

            assertEquals(1, agregado.getId());
            assertEquals(1, productoController.listarTodos().size());
        }

        @Test
        @DisplayName("ids autogenerados sucesivos son distintos e incrementales")
        void idsSucesivosSonIncrementales() throws Exception {
            Producto p1 = productoController.agregarProducto(bebida("Bebida A", 1.0));
            Producto p2 = productoController.agregarProducto(bebida("Bebida B", 1.0));

            assertEquals(1, p1.getId());
            assertEquals(2, p2.getId());
            assertNotEquals(p1.getId(), p2.getId());
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el producto es null")
        void rechazaProductoNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> productoController.agregarProducto(null));
        }

        @Test
        @DisplayName("lanza IllegalStateException si el producto ya tiene id, y no deja nada guardado (rollback)")
        void rechazaProductoQueYaTieneId() throws Exception {
            Pizza conId = new Pizza(5, "Margarita", Map.of(Size.MEDIANA, new BigDecimal("8.50")), List.of(tomate, queso));

            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> productoController.agregarProducto(conId));

            assertEquals("El producto ya tiene el id 5", error.getMessage());
            assertEquals(5, conId.getId());
            assertTrue(productoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("lanza ProductoYaExisteException si el nombre ya existe, aunque cambien las mayúsculas")
        void rechazaNombreRepetido() throws Exception {
            productoController.agregarProducto(bebida("Agua", 1.5));

            ProductoYaExisteException error = assertThrows(ProductoYaExisteException.class,
                    () -> productoController.agregarProducto(bebida("AGUA", 2.0)));

            assertEquals("Ya existe un producto con el nombre: AGUA", error.getMessage());
            assertEquals(1, productoController.listarTodos().size());
        }

        @Test
        @DisplayName("un nombre con comillas no se trata como SQL: no se deja engañar por una inyección")
        void nombreConInyeccionSqlNoChocaConOtros() throws Exception {
            productoController.agregarProducto(bebida("Agua", 1.5));

            // Si el nombre se pegara al SQL, quedaria WHERE nombre = 'x' OR '1'='1' y "encontraria" el agua
            Producto raro = productoController.agregarProducto(bebida("x' OR '1'='1", 2.0));

            assertEquals("x' OR '1'='1", productoController.buscarPorId(raro.getId()).getNombre());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("lanza IllegalArgumentException si el nombre falta o está en blanco")
        void rechazaNombreVacio(String nombre) throws Exception {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> productoController.agregarProducto(bebida(nombre, 1.5)));

            assertEquals("El nombre es un dato obligatorio", error.getMessage());
            assertTrue(productoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("si un ingrediente no está guardado, MySQL lo rechaza y no queda nada del producto (rollback)")
        void ingredienteNoGuardadoDeshaceTodo() throws Exception {
            Ingrediente sinGuardar = new Ingrediente(999, "Piña", 10);
            Pizza hawaiana = new Pizza(0, "Hawaiana", Map.of(Size.MEDIANA, new BigDecimal("9.50")), List.of(tomate, sinGuardar));

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> productoController.agregarProducto(hawaiana));

            assertEquals(0, hawaiana.getId());
            assertTrue(productoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("un ingrediente repetido en el mismo producto lo rechaza MySQL y no se guarda nada")
        void ingredienteRepetidoDeshaceTodo() throws Exception {
            Pizza dobleTomate = new Pizza(0, "Doble tomate", Map.of(Size.MEDIANA, new BigDecimal("8.00")), List.of(tomate, tomate));

            assertThrows(SQLIntegrityConstraintViolationException.class, () -> productoController.agregarProducto(dobleTomate));

            assertTrue(productoController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("un producto no puede tener precio 0 ni negativo")
        void rechazaPrecioCeroONegativo() {
            Ingrediente tomate = new Ingrediente(1, "Tomate", 100);

            assertThrows(IllegalArgumentException.class, () -> bebida("Gratis", 0.0));
            assertThrows(IllegalArgumentException.class, () -> bebida("Negativa", -1.0));
            assertThrows(IllegalArgumentException.class,
                    () -> new Pasta(0, "Gratis", BigDecimal.ZERO, List.of(tomate)));
        }

        @Test
        @DisplayName("una pizza o una bebida tienen que venderse al menos en un tamaño")
        void rechazaConfiguracionesVacias() {
            Ingrediente tomate = new Ingrediente(1, "Tomate", 100);

            IllegalArgumentException errorPizza = assertThrows(IllegalArgumentException.class,
                    () -> new Pizza(0, "Sin tamaños", Map.of(), List.of(tomate)));
            IllegalArgumentException errorBebida = assertThrows(IllegalArgumentException.class,
                    () -> new Bebida(0, "Sin tamaños", null));

            assertEquals("Debe tener al menos un tamaño con su precio", errorPizza.getMessage());
            assertEquals("Debe tener al menos un tamaño con su precio", errorBebida.getMessage());
        }

        @Test
        @DisplayName("una pizza o una pasta no pueden tener ingredientes null")
        void rechazaIngredientesNull() {
            Ingrediente tomate = new Ingrediente(1, "Tomate", 100);
            List<Ingrediente> conNull = Arrays.asList(tomate, null);

            assertThrows(IllegalArgumentException.class,
                    () -> new Pizza(0, "Rota", Map.of(Size.MEDIANA, new BigDecimal("8.50")), conNull));
            assertThrows(IllegalArgumentException.class,
                    () -> new Pasta(0, "Rota", new BigDecimal("9.00"), conNull));
        }

        @Test
        @DisplayName("una pizza o una pasta deben tener al menos un ingrediente")
        void rechazaListaDeIngredientesVacia() {
            IllegalArgumentException errorPizza = assertThrows(IllegalArgumentException.class,
                    () -> new Pizza(0, "Vacía", Map.of(Size.MEDIANA, new BigDecimal("8.50")), List.of()));
            IllegalArgumentException errorPasta = assertThrows(IllegalArgumentException.class,
                    () -> new Pasta(0, "Vacía", new BigDecimal("9.00"), List.of()));

            assertEquals("La pizza debe tener al menos un ingrediente", errorPizza.getMessage());
            assertEquals("La pasta debe tener al menos un ingrediente", errorPasta.getMessage());
        }

        @Test
        @DisplayName("no se puede añadir un ingrediente null a una pizza o a una pasta")
        void rechazaAnadirIngredienteNull() {
            Ingrediente tomate = new Ingrediente(1, "Tomate", 100);
            Pizza pizza = new Pizza(0, "Margarita", Map.of(Size.MEDIANA, new BigDecimal("8.50")), List.of(tomate));
            Pasta pasta = new Pasta(0, "Napolitana", new BigDecimal("9.00"), List.of(tomate));

            NullPointerException errorPizza = assertThrows(NullPointerException.class, () -> pizza.addIngrediente(null));
            NullPointerException errorPasta = assertThrows(NullPointerException.class, () -> pasta.addIngrediente(null));

            assertEquals("El ingrediente no puede ser null", errorPizza.getMessage());
            assertEquals("El ingrediente no puede ser null", errorPasta.getMessage());
            assertEquals(1, pizza.getIngredientes().size());
        }
    }

    @Nested
    @DisplayName("actualizarProducto()")
    class ActualizarProducto {

        @Test
        @DisplayName("sustituye el producto existente por el actualizado, conservando el id")
        void actualizaProductoExistente() throws Exception {
            Producto original = productoController.agregarProducto(bebida("Agua", 1.5));
            Producto actualizado = new Bebida(original.getId(), "Agua con gas", Map.of(Size.MEDIANA, new BigDecimal("1.80")));

            productoController.actualizarProducto(actualizado);

            Producto encontrado = productoController.buscarPorId(original.getId());
            assertEquals("Agua con gas", encontrado.getNombre());
            assertEquals(new BigDecimal("1.80"), encontrado.getPrecio(Size.MEDIANA));
            // Los tamanos se sustituyen enteros: el pequeno de antes ya no esta
            assertEquals(Map.of(Size.MEDIANA, new BigDecimal("1.80")), ((Bebida) encontrado).getConfiguraciones());
            assertEquals(1, productoController.listarTodos().size());
        }

        @Test
        @DisplayName("cambia los ingredientes, los tamaños y el vegano de una pizza")
        void actualizaIngredientesDeUnaPizza() throws Exception {
            long id = productoController.agregarProducto(margarita()).getId();
            Pizza soloQueso = new Pizza(id, "Margarita", Map.of(Size.PEQUENYA, new BigDecimal("7.00")), List.of(queso));
            soloQueso.setVegano(true);

            productoController.actualizarProducto(soloQueso);

            Pizza leida = (Pizza) productoController.buscarPorId(id);
            assertEquals(List.of(queso), leida.getIngredientes());
            assertEquals(Map.of(Size.PEQUENYA, new BigDecimal("7.00")), leida.getConfiguraciones());
            assertTrue(leida.isVegano());
        }

        @Test
        @DisplayName("cambia el precio y el vegano de una pasta")
        void actualizaPrecioDeUnaPasta() throws Exception {
            long id = productoController.agregarProducto(
                    new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate))).getId();
            Pasta masCara = new Pasta(id, "Arrabbiata", new BigDecimal("9.75"), List.of(tomate));
            masCara.setVegano(true);

            productoController.actualizarProducto(masCara);

            Pasta leida = (Pasta) productoController.buscarPorId(id);
            assertEquals(new BigDecimal("9.75"), leida.getPrecio());
            assertTrue(leida.isVegano());
        }

        @Test
        @DisplayName("no deja cambiar el tipo: una bebida no puede pasar a ser una pizza")
        void rechazaCambioDeTipo() throws Exception {
            long id = productoController.agregarProducto(bebida("Agua", 1.5)).getId();
            Pizza pizzaConElMismoId = new Pizza(id, "Agua", Map.of(Size.MEDIANA, new BigDecimal("8.00")), List.of(tomate));

            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> productoController.actualizarProducto(pizzaConElMismoId));

            assertEquals("El producto " + id + " es Bebida y no puede pasar a ser Pizza", error.getMessage());
            assertInstanceOf(Bebida.class, productoController.buscarPorId(id));
        }

        @Test
        @DisplayName("puede conservar su propio nombre, pero no ponerse el de otro producto")
        void rechazaNombreDeOtroProducto() throws Exception {
            productoController.agregarProducto(bebida("Agua", 1.5));
            long refrescoId = productoController.agregarProducto(bebida("Refresco", 2.0)).getId();

            productoController.actualizarProducto(new Bebida(refrescoId, "Refresco", Map.of(Size.GRANDE, new BigDecimal("3.00"))));
            ProductoYaExisteException error = assertThrows(ProductoYaExisteException.class,
                    () -> productoController.actualizarProducto(
                            new Bebida(refrescoId, "agua", Map.of(Size.GRANDE, new BigDecimal("3.00")))));

            assertEquals("Ya existe otro producto con el nombre: agua", error.getMessage());
            assertEquals("Refresco", productoController.buscarPorId(refrescoId).getNombre());
        }

        @Test
        @DisplayName("si falla a mitad (un ingrediente no guardado), no cambia nada del producto (rollback)")
        void falloAMitadNoCambiaNada() throws Exception {
            long id = productoController.agregarProducto(margarita()).getId();
            Pizza conIngredienteNoGuardado = new Pizza(id, "Margarita picante",
                    Map.of(Size.PEQUENYA, new BigDecimal("7.00")), List.of(new Ingrediente(999, "Guindilla", 5)));

            assertThrows(SQLIntegrityConstraintViolationException.class,
                    () -> productoController.actualizarProducto(conIngredienteNoGuardado));

            Pizza leida = (Pizza) productoController.buscarPorId(id);
            assertEquals("Margarita", leida.getNombre());
            assertEquals(List.of(tomate, queso), leida.getIngredientes());
            assertEquals(2, leida.getConfiguraciones().size());
        }

        @Test
        @DisplayName("lanza ProductoNoEncontradoException si el producto no existe")
        void rechazaProductoInexistente() {
            Producto inexistente = new Bebida(999, "Fantasma", Map.of(Size.PEQUENYA, new BigDecimal("1.00")));

            assertThrows(ProductoNoEncontradoException.class,
                    () -> productoController.actualizarProducto(inexistente));
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el producto es null")
        void rechazaProductoNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> productoController.actualizarProducto(null));
        }
    }

    @Nested
    @DisplayName("eliminarProducto()")
    class EliminarProducto {

        @Test
        @DisplayName("elimina el producto del catálogo")
        void eliminaProductoExistente() throws Exception {
            Producto p1 = productoController.agregarProducto(bebida("Agua", 1.5));
            Producto p2 = productoController.agregarProducto(bebida("Refresco", 2.0));

            productoController.eliminarProducto(p1.getId());

            assertEquals(1, productoController.listarTodos().size());
            assertThrows(ProductoNoEncontradoException.class,
                    () -> productoController.buscarPorId(p1.getId()));
            assertEquals(p2, productoController.buscarPorId(p2.getId()));
        }

        @Test
        @DisplayName("borrar una pizza no borra sus ingredientes, y estos dejan de estar en uso")
        void eliminarPizzaConservaLosIngredientes() throws Exception {
            long id = productoController.agregarProducto(margarita()).getId();

            productoController.eliminarProducto(id);

            assertEquals(List.of(tomate, queso), ingredienteController.listarTodos());
            ingredienteController.eliminar(tomate.getId());
            assertEquals(List.of(queso), ingredienteController.listarTodos());
        }

        @Test
        @DisplayName("lanza ProductoEnUsoException si el producto ya se ha pedido, y no lo borra")
        void rechazaProductoYaPedido() throws Exception {
            long aguaId = productoController.agregarProducto(bebida("Agua", 1.5)).getId();
            ClienteController clienteController = new ClienteController();
            Cliente ana = clienteController.registrar(new Cliente(0, "12345678A", "Ana García",
                    "Calle Falsa 123", "600111222", "ana@test.com", "password123"));
            new PedidoController(clienteController, productoController).addLineaPedido(ana.getId(), aguaId, 1, Size.PEQUENYA);

            ProductoEnUsoException error = assertThrows(ProductoEnUsoException.class,
                    () -> productoController.eliminarProducto(aguaId));

            assertEquals("El producto Agua ya se ha pedido y no se puede borrar", error.getMessage());
            assertEquals("Agua", productoController.buscarPorId(aguaId).getNombre());
        }

        @Test
        @DisplayName("lanza ProductoNoEncontradoException si el producto no existe")
        void rechazaProductoInexistente() {
            assertThrows(ProductoNoEncontradoException.class,
                    () -> productoController.eliminarProducto(999));
        }
    }

    @Nested
    @DisplayName("listarIngredientes()")
    class ListarIngredientes {

        @Test
        @DisplayName("devuelve los ingredientes del producto en el orden en que se guardaron")
        void devuelveLosIngredientesDelProducto() throws Exception {
            long id = productoController.agregarProducto(margarita()).getId();

            List<Ingrediente> ingredientes = productoController.listarIngredientes(id);

            assertEquals(List.of(tomate, queso), ingredientes);
            assertEquals("Tomate", ingredientes.get(0).getNombre());
            assertEquals(50, ingredientes.get(1).getStock());
        }

        @Test
        @DisplayName("una bebida no tiene ingredientes: devuelve una lista vacía")
        void bebidaSinIngredientes() throws Exception {
            long id = productoController.agregarProducto(bebida("Agua", 1.5)).getId();

            assertTrue(productoController.listarIngredientes(id).isEmpty());
        }

        @Test
        @DisplayName("lanza ProductoNoEncontradoException si el producto no existe")
        void rechazaProductoInexistente() {
            assertThrows(ProductoNoEncontradoException.class, () -> productoController.listarIngredientes(999));
        }
    }

    @Nested
    @DisplayName("importarIngredientes() y exportarIngredientes()")
    class IngredientesCsv {

        private Path fichero;

        @BeforeEach
        void crearFicheroTemporal() throws IOException {
            fichero = Files.createTempFile("ingredientes", ".csv");
        }

        @AfterEach
        void borrarFicheroTemporal() throws IOException {
            Files.deleteIfExists(fichero);
        }

        private List<Ingrediente> ingredientesDeEjemplo() {
            return List.of(
                    new Ingrediente(7, "Tomate", 100),
                    new Ingrediente(8, "Mozzarella", 50));
        }

        @Test
        @DisplayName("el CSV usa ';' como separador y no contiene la columna id")
        void csvConSeparadorPuntoYComaSinId() throws IOException {
            productoController.exportarIngredientes(ingredientesDeEjemplo(), fichero);

            List<String> lineas = Files.readAllLines(fichero);
            assertEquals(3, lineas.size());
            String cabecera = lineas.get(0).toUpperCase();
            assertTrue(cabecera.contains(";"));
            assertFalse(cabecera.contains("ID"));
            assertTrue(cabecera.contains("NOMBRE"));
            assertTrue(cabecera.contains("STOCK DISPONIBLE"));
        }

        @Test
        @DisplayName("exportar e importar conserva nombre y stock; el id llega a 0")
        void exportarEImportarConservaLosDatos() throws IOException {
            productoController.exportarIngredientes(ingredientesDeEjemplo(), fichero);

            List<Ingrediente> importados = productoController.importarIngredientes(fichero);

            assertEquals(2, importados.size());
            Ingrediente tomate = importados.stream()
                    .filter(i -> i.getNombre().equals("Tomate"))
                    .findFirst()
                    .orElseThrow();
            assertEquals(100, tomate.getStock());
            assertEquals(0, tomate.getId());
        }

        @Test
        @DisplayName("los ingredientes importados sin id son distintos entre si")
        void importadosSinIdSonDistintos() throws IOException {
            productoController.exportarIngredientes(ingredientesDeEjemplo(), fichero);

            List<Ingrediente> importados = productoController.importarIngredientes(fichero);

            assertNotEquals(importados.get(0), importados.get(1));
            assertEquals(2, new HashSet<>(importados).size());
        }

        @Test
        @DisplayName("lanza IOException si el fichero a importar no existe")
        void importarFicheroInexistente() throws IOException {
            Files.deleteIfExists(fichero);

            assertThrows(IOException.class, () -> productoController.importarIngredientes(fichero));
        }

        @Test
        @DisplayName("lanza IOException si el stock del CSV no es un número y dice en qué línea está")
        void importarCsvInvalido() throws IOException {
            Files.writeString(fichero, "NOMBRE;STOCK DISPONIBLE\nTomate;mucho\n");

            IOException error = assertThrows(IOException.class, () -> productoController.importarIngredientes(fichero));
            assertTrue(error.getMessage().contains("linea 2"));
        }

        @Test
        @DisplayName("lanza IOException si el CSV tiene unas comillas sin cerrar")
        void importarCsvConComillasSinCerrar() throws IOException {
            Files.writeString(fichero, "NOMBRE;STOCK DISPONIBLE\n\"Tomate;100\n");

            assertThrows(IOException.class, () -> productoController.importarIngredientes(fichero));
        }

        @Test
        @DisplayName("lanza NullPointerException si la lista a exportar es null")
        void exportarListaNull() {
            assertThrows(NullPointerException.class,
                    () -> productoController.exportarIngredientes(null, fichero));
        }
    }

    @Nested
    @DisplayName("importarProductos() y exportarProductos()")
    class ProductosJson {

        private Path fichero;

        @BeforeEach
        void crearFicheroTemporal() throws IOException {
            fichero = Files.createTempFile("productos", ".json");
        }

        @AfterEach
        void borrarFicheroTemporal() throws IOException {
            Files.deleteIfExists(fichero);
        }

        private void agregarProductosDeEjemplo() throws Exception {
            productoController.agregarProducto(margarita());
            Pasta arrabbiata = new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate));
            arrabbiata.setVegano(true);
            productoController.agregarProducto(arrabbiata);
            productoController.agregarProducto(new Bebida(0, "Agua", Map.of(Size.PEQUENYA, new BigDecimal("1.50"))));
        }

        @Test
        @DisplayName("el JSON no contiene ningún id ni el atributo calculado, y cada producto lleva su 'tipo'")
        void jsonSinIdsNiAtributosCalculados() throws Exception {
            agregarProductosDeEjemplo();
            productoController.exportarProductos(fichero);

            JsonNode raiz = new ObjectMapper().readTree(fichero.toFile());
            assertEquals(3, raiz.size());
            for (JsonNode producto : raiz) {
                assertFalse(producto.has("id"));
                assertTrue(producto.has("tipo"));
                if (producto.has("ingredientes")) {
                    for (JsonNode ingrediente : producto.get("ingredientes")) {
                        assertFalse(ingrediente.has("id"));
                    }
                }
            }
            assertEquals("pizza", raiz.get(0).get("tipo").asText());
            assertEquals("pasta", raiz.get(1).get("tipo").asText());
            assertEquals("bebida", raiz.get(2).get("tipo").asText());
        }

        @Test
        @DisplayName("exportar e importar conserva tipos, atributos e ingredientes anidados")
        void exportarEImportarConservaLosDatos() throws Exception {
            agregarProductosDeEjemplo();
            productoController.exportarProductos(fichero);

            List<Producto> importados = productoController.importarProductos(fichero);

            assertEquals(3, importados.size());

            Producto p1 = importados.get(0);
            assertTrue(p1 instanceof Pizza);
            assertEquals("Margarita", p1.getNombre());
            assertEquals(Map.of(Size.MEDIANA, new BigDecimal("8.50"), Size.GRANDE, new BigDecimal("11.00")),
                    ((Pizza) p1).getConfiguraciones());
            assertEquals(2, ((Pizza) p1).getIngredientes().size());
            assertEquals("Tomate", ((Pizza) p1).getIngredientes().get(0).getNombre());
            assertEquals(100, ((Pizza) p1).getIngredientes().get(0).getStock());
            assertFalse(((Pizza) p1).isVegano());

            Producto p2 = importados.get(1);
            assertTrue(p2 instanceof Pasta);
            assertEquals(1, ((Pasta) p2).getIngredientes().size());
            assertTrue(((Pasta) p2).isVegano());
            assertEquals(new BigDecimal("9.00"), ((Pasta) p2).getPrecio());

            Producto p3 = importados.get(2);
            assertTrue(p3 instanceof Bebida);
            assertEquals("Agua", p3.getNombre());
            assertEquals(Map.of(Size.PEQUENYA, new BigDecimal("1.50")), ((Bebida) p3).getConfiguraciones());
        }

        @Test
        @DisplayName("importar no toca el catálogo y los productos llegan sin id: el id se asigna al agregarlos")
        void importadosSinIdHastaAgregarlosAlCatalogo() throws Exception {
            agregarProductosDeEjemplo();
            productoController.exportarProductos(fichero);

            List<Producto> importados = productoController.importarProductos(fichero);
            assertTrue(importados.stream().allMatch(p -> p.getId() == 0));
            assertEquals(3, productoController.listarTodos().size());

            // El nombre no se puede repetir: para volver a agregar el agua importada, primero se borra la que habia
            productoController.eliminarProducto(3);
            Producto agua = productoController.agregarProducto(importados.get(2));

            assertEquals(4, agua.getId());
            assertEquals("Agua", productoController.buscarPorId(4).getNombre());
        }

        @Test
        @DisplayName("los productos importados sin id son distintos entre si")
        void importadosSinIdSonDistintos() throws Exception {
            agregarProductosDeEjemplo();
            productoController.exportarProductos(fichero);

            List<Producto> importados = productoController.importarProductos(fichero);

            assertNotEquals(importados.get(0), importados.get(1));
            assertEquals(3, new HashSet<>(importados).size());
        }

        @Test
        @DisplayName("lanza IOException si el fichero a importar no existe")
        void importarFicheroInexistente() throws IOException {
            Files.deleteIfExists(fichero);

            assertThrows(IOException.class, () -> productoController.importarProductos(fichero));
        }

        @Test
        @DisplayName("lanza IOException si el fichero no tiene un formato JSON valido")
        void importarJsonInvalido() throws IOException {
            Files.writeString(fichero, "esto no es JSON [");

            assertThrows(IOException.class, () -> productoController.importarProductos(fichero));
        }

        @Test
        @DisplayName("con el catálogo vacío exporta una lista vacía")
        void exportarCatalogoVacio() throws Exception {
            productoController.exportarProductos(fichero);

            assertTrue(productoController.importarProductos(fichero).isEmpty());
        }

        @Test
        @DisplayName("un fichero que solo contiene null se importa como una lista vacía")
        void importarFicheroConNull() throws IOException {
            Files.writeString(fichero, "null");

            assertTrue(productoController.importarProductos(fichero).isEmpty());
        }

        @Test
        @DisplayName("lanza IOException si la lista contiene un producto null y dice en qué posición está")
        void importarListaConProductoNull() throws IOException {
            Files.writeString(fichero, "[{\"tipo\":\"bebida\",\"nombre\":\"Agua\",\"configuraciones\":{\"PEQUENYA\":1.50}}, null]");

            IOException error = assertThrows(IOException.class, () -> productoController.importarProductos(fichero));
            assertTrue(error.getMessage().contains("posicion 2"));
        }
    }

    @Nested
    @DisplayName("equals() y hashCode() de Producto e Ingrediente")
    class IgualdadPorId {

        @Test
        @DisplayName("dos productos con el mismo id son iguales y tienen el mismo hashCode; con distinto id no")
        void productosIgualesPorId() {
            Producto agua = new Bebida(5, "Agua", Map.of(Size.PEQUENYA, new BigDecimal("1.50")));
            Producto aguaConGas = new Bebida(5, "Agua con gas", Map.of(Size.MEDIANA, new BigDecimal("1.80")));

            assertEquals(agua, aguaConGas);
            assertEquals(agua.hashCode(), aguaConGas.hashCode());
            assertNotEquals(agua, new Bebida(6, "Agua", Map.of(Size.PEQUENYA, new BigDecimal("1.50"))));
        }

        @Test
        @DisplayName("dos ingredientes con el mismo id son iguales y tienen el mismo hashCode; con distinto id no")
        void ingredientesIgualesPorId() {
            Ingrediente tomate = new Ingrediente(7, "Tomate", 100);
            Ingrediente tomateSinStock = new Ingrediente(7, "Tomate", 0);

            assertEquals(tomate, tomateSinStock);
            assertEquals(tomate.hashCode(), tomateSinStock.hashCode());
            assertNotEquals(tomate, new Ingrediente(8, "Tomate", 100));
        }
    }
}