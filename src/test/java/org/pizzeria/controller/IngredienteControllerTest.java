package org.pizzeria.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.pizzeria.exception.IngredienteEnUsoException;
import org.pizzeria.exception.IngredienteNoEncontradoException;
import org.pizzeria.exception.IngredienteYaExisteException;
import org.pizzeria.model.product.Ingrediente;
import org.pizzeria.model.product.Pasta;
import org.pizzeria.utils.EsquemaBaseDatos;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@code IngredienteController}: alta, búsquedas, listado, actualización y borrado.
 * <p>
 * Necesita MySQL en marcha con el esquema {@code pizzeria-jdbc} (ver {@code DatabaseConf}).
 * Antes de cada test se borran y se vuelven a crear las tablas, así cada test empieza desde cero.
 * Cada clase {@code @Nested} agrupa los tests de un método; el {@code @DisplayName} de cada test
 * explica qué comprueba.
 */
class IngredienteControllerTest {

    private IngredienteController ingredienteController;

    @BeforeEach
    void setUp() throws SQLException {
        // Los ingredientes se guardan en MySQL: cada test empieza con las tablas vacias (y los ids otra vez desde 1)
        EsquemaBaseDatos.borrarYCrearTablas();
        ingredienteController = new IngredienteController();
    }

    // Sin id: se lo pone MySQL al guardarlo
    private static Ingrediente ingrediente(String nombre, int stock) {
        return new Ingrediente(0, nombre, stock);
    }

    @Nested
    @DisplayName("agregar()")
    class Agregar {

        @Test
        @DisplayName("guarda un ingrediente válido y le asigna un id autoincremental")
        void agregaIngredienteValido() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));
            Ingrediente queso = ingredienteController.agregar(ingrediente("Mozzarella", 50));

            assertEquals(1, tomate.getId());
            assertEquals(2, queso.getId());
            assertEquals(2, ingredienteController.listarTodos().size());
        }

        @Test
        @DisplayName("guarda en la base de datos el nombre y el stock")
        void guardaTodosLosDatos() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));

            Ingrediente leido = ingredienteController.buscarPorId(tomate.getId());

            assertNotSame(tomate, leido);
            assertEquals("Tomate", leido.getNombre());
            assertEquals(100, leido.getStock());
        }

        @Test
        @DisplayName("acepta un ingrediente con stock 0 (agotado)")
        void aceptaStockCero() throws Exception {
            Ingrediente agotado = ingredienteController.agregar(ingrediente("Albahaca", 0));

            assertEquals(0, ingredienteController.buscarPorId(agotado.getId()).getStock());
        }

        @Test
        @DisplayName("lanza IngredienteYaExisteException si el nombre ya existe, aunque cambien las mayúsculas")
        void rechazaNombreRepetido() throws Exception {
            ingredienteController.agregar(ingrediente("Tomate", 100));

            IngredienteYaExisteException error = assertThrows(IngredienteYaExisteException.class,
                    () -> ingredienteController.agregar(ingrediente("TOMATE", 20)));

            assertEquals("Ya existe un ingrediente con el nombre: TOMATE", error.getMessage());
            assertEquals(1, ingredienteController.listarTodos().size());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("lanza IllegalArgumentException si el nombre falta o está en blanco")
        void rechazaNombreVacio(String nombre) throws SQLException {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> ingredienteController.agregar(ingrediente(nombre, 100)));

            assertEquals("El nombre es un dato obligatorio", error.getMessage());
            assertTrue(ingredienteController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el stock es negativo")
        void rechazaStockNegativo() throws SQLException {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> ingredienteController.agregar(ingrediente("Tomate", -1)));

            assertEquals("El stock no puede ser negativo", error.getMessage());
            assertTrue(ingredienteController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("lanza IllegalArgumentException si el ingrediente es null")
        void rechazaIngredienteNull() {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> ingredienteController.agregar(null));

            assertEquals("El ingrediente no puede ser null", error.getMessage());
        }

        @Test
        @DisplayName("lanza IllegalStateException si el ingrediente ya tiene id, y no lo deja guardado")
        void rechazaIngredienteQueYaTieneId() throws SQLException {
            Ingrediente conId = new Ingrediente(5, "Tomate", 100);

            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> ingredienteController.agregar(conId));

            assertEquals("El ingrediente ya tiene el id 5", error.getMessage());
            assertEquals(5, conId.getId());
            assertTrue(ingredienteController.listarTodos().isEmpty());
        }
    }

    @Nested
    @DisplayName("buscarPorId() y buscarPorNombre()")
    class Buscar {

        @Test
        @DisplayName("buscarPorId encuentra un ingrediente existente")
        void buscarPorIdEncuentraIngrediente() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));

            assertEquals(tomate, ingredienteController.buscarPorId(tomate.getId()));
        }

        @Test
        @DisplayName("buscarPorId lanza IngredienteNoEncontradoException si no existe")
        void buscarPorIdRechazaInexistente() {
            IngredienteNoEncontradoException error = assertThrows(IngredienteNoEncontradoException.class,
                    () -> ingredienteController.buscarPorId(999));

            assertEquals("No existe ningún ingrediente con id 999", error.getMessage());
        }

        @Test
        @DisplayName("buscarPorNombre encuentra el ingrediente sin distinguir mayúsculas")
        void buscarPorNombreIgnoraMayusculas() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));

            assertEquals(tomate, ingredienteController.buscarPorNombre("tomate").orElseThrow());
        }

        @Test
        @DisplayName("buscarPorNombre devuelve Optional vacío si no existe")
        void buscarPorNombreVacioSiNoExiste() throws SQLException {
            assertTrue(ingredienteController.buscarPorNombre("Piña").isEmpty());
        }

        @Test
        @DisplayName("buscarPorNombre no se deja engañar por una inyección SQL: busca el texto tal cual")
        void buscarPorNombreEvitaInyeccionSql() throws Exception {
            ingredienteController.agregar(ingrediente("Tomate", 100));

            // Si el nombre se pegara al SQL, quedaria WHERE nombre = '' OR '1'='1' y saldria el tomate
            assertTrue(ingredienteController.buscarPorNombre("' OR '1'='1").isEmpty());
        }
    }

    @Nested
    @DisplayName("listarTodos()")
    class ListarTodos {

        @Test
        @DisplayName("sin ingredientes devuelve una lista vacía")
        void listaVaciaAlPrincipio() throws SQLException {
            assertTrue(ingredienteController.listarTodos().isEmpty());
        }

        @Test
        @DisplayName("devuelve una lista inmutable (no se puede modificar desde fuera)")
        void listaEsInmutable() throws Exception {
            ingredienteController.agregar(ingrediente("Tomate", 100));
            List<Ingrediente> todos = ingredienteController.listarTodos();

            assertThrows(UnsupportedOperationException.class, () -> todos.add(ingrediente("Intruso", 1)));
        }
    }

    @Nested
    @DisplayName("actualizar()")
    class Actualizar {

        @Test
        @DisplayName("guarda el nombre y el stock nuevos y no toca a los demás")
        void actualizaSoloEseIngrediente() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));
            Ingrediente queso = ingredienteController.agregar(ingrediente("Mozzarella", 50));

            ingredienteController.actualizar(new Ingrediente(tomate.getId(), "Tomate cherry", 80));

            Ingrediente leido = ingredienteController.buscarPorId(tomate.getId());
            assertEquals("Tomate cherry", leido.getNombre());
            assertEquals(80, leido.getStock());
            assertEquals(50, ingredienteController.buscarPorId(queso.getId()).getStock());
        }

        @Test
        @DisplayName("puede conservar su propio nombre: solo cambia el stock")
        void conservaSuPropioNombre() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));

            ingredienteController.actualizar(new Ingrediente(tomate.getId(), "Tomate", 10));

            assertEquals(10, ingredienteController.buscarPorId(tomate.getId()).getStock());
        }

        @Test
        @DisplayName("lanza IngredienteYaExisteException si se le pone el nombre de otro ingrediente")
        void rechazaNombreDeOtroIngrediente() throws Exception {
            ingredienteController.agregar(ingrediente("Tomate", 100));
            Ingrediente queso = ingredienteController.agregar(ingrediente("Mozzarella", 50));

            IngredienteYaExisteException error = assertThrows(IngredienteYaExisteException.class,
                    () -> ingredienteController.actualizar(new Ingrediente(queso.getId(), "tomate", 50)));

            assertEquals("Ya existe otro ingrediente con el nombre: tomate", error.getMessage());
            assertEquals("Mozzarella", ingredienteController.buscarPorId(queso.getId()).getNombre());
        }

        @Test
        @DisplayName("lanza IngredienteNoEncontradoException si el ingrediente no existe")
        void rechazaIngredienteInexistente() {
            IngredienteNoEncontradoException error = assertThrows(IngredienteNoEncontradoException.class,
                    () -> ingredienteController.actualizar(new Ingrediente(999, "Tomate", 100)));

            assertEquals("No existe ningún ingrediente con id 999", error.getMessage());
        }

        @Test
        @DisplayName("comprueba los datos igual que agregar, y no cambia nada si no son válidos")
        void rechazaDatosNoValidos() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));

            assertThrows(IllegalArgumentException.class,
                    () -> ingredienteController.actualizar(new Ingrediente(tomate.getId(), "Tomate", -5)));

            assertEquals(100, ingredienteController.buscarPorId(tomate.getId()).getStock());
        }
    }

    @Nested
    @DisplayName("eliminar()")
    class Eliminar {

        @Test
        @DisplayName("borra el ingrediente de la base de datos y no toca a los demás")
        void eliminaSoloEseIngrediente() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));
            Ingrediente queso = ingredienteController.agregar(ingrediente("Mozzarella", 50));

            ingredienteController.eliminar(tomate.getId());

            assertThrows(IngredienteNoEncontradoException.class, () -> ingredienteController.buscarPorId(tomate.getId()));
            assertEquals(List.of(queso), ingredienteController.listarTodos());
        }

        @Test
        @DisplayName("lanza IngredienteEnUsoException si algún producto lo usa, y no lo borra")
        void rechazaIngredienteEnUso() throws Exception {
            Ingrediente tomate = ingredienteController.agregar(ingrediente("Tomate", 100));
            new ProductoController().agregarProducto(new Pasta(0, "Arrabbiata", new BigDecimal("9.00"), List.of(tomate)));

            IngredienteEnUsoException error = assertThrows(IngredienteEnUsoException.class,
                    () -> ingredienteController.eliminar(tomate.getId()));

            assertEquals("El ingrediente Tomate lo usa algún producto y no se puede borrar", error.getMessage());
            assertEquals(List.of(tomate), ingredienteController.listarTodos());
        }

        @Test
        @DisplayName("lanza IngredienteNoEncontradoException si el ingrediente no existe")
        void rechazaIngredienteInexistente() {
            IngredienteNoEncontradoException error = assertThrows(IngredienteNoEncontradoException.class,
                    () -> ingredienteController.eliminar(999));

            assertEquals("No existe ningún ingrediente con id 999", error.getMessage());
        }
    }
}
