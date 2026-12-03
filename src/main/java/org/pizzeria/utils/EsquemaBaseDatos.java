package org.pizzeria.utils;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Crea y borra las tablas de la base de datos.
 * <p>
 * Tablas: {@code cliente}, {@code ingrediente}, {@code producto} (con sus subtablas {@code pizza},
 * {@code pasta} y {@code bebida}), {@code configuracion} (precio por tamaño),
 * {@code producto_ingrediente}, {@code pedido} y {@code linea_pedido}.
 */
public final class EsquemaBaseDatos {

    // Direccion y telefono son opcionales (NULL); el resto, obligatorios. DNI y email no se pueden repetir
    private static final String CREAR_CLIENTE = """
            CREATE TABLE IF NOT EXISTS cliente (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                dni VARCHAR(255) NOT NULL UNIQUE,
                nombre VARCHAR(255) NOT NULL,
                direccion VARCHAR(255) NULL,
                telefono VARCHAR(255) NULL,
                email VARCHAR(255) NOT NULL UNIQUE,
                password VARCHAR(255) NOT NULL
            )""";

    // El nombre no se repite (MySQL no distingue mayusculas: Tomate y tomate son el mismo) y el stock no puede ser negativo
    private static final String CREAR_INGREDIENTE = """
            CREATE TABLE IF NOT EXISTS ingrediente (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                nombre VARCHAR(255) NOT NULL UNIQUE,
                stock INT NOT NULL CHECK (stock >= 0)
            )""";

    // Herencia Joined: lo comun a todos los productos. El nombre no se repite (sin distinguir mayusculas)
    private static final String CREAR_PRODUCTO = """
            CREATE TABLE IF NOT EXISTS producto (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                nombre VARCHAR(255) NOT NULL UNIQUE
            )""";

    // Cada subtabla usa el id del producto como clave primaria y foranea a la vez.
    // Al borrar el producto se borra su fila (ON DELETE CASCADE); si cambiara su id, lo sigue (ON UPDATE CASCADE)
    private static final String CREAR_PIZZA = """
            CREATE TABLE IF NOT EXISTS pizza (
                id BIGINT PRIMARY KEY,
                vegano BOOLEAN NOT NULL DEFAULT FALSE,
                FOREIGN KEY (id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE CASCADE
            )""";

    // La pasta no tiene tamanos: su unico precio va aqui
    private static final String CREAR_PASTA = """
            CREATE TABLE IF NOT EXISTS pasta (
                id BIGINT PRIMARY KEY,
                precio DECIMAL(10, 2) NOT NULL CHECK (precio > 0),
                vegano BOOLEAN NOT NULL DEFAULT FALSE,
                FOREIGN KEY (id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE CASCADE
            )""";

    private static final String CREAR_BEBIDA = """
            CREATE TABLE IF NOT EXISTS bebida (
                id BIGINT PRIMARY KEY,
                FOREIGN KEY (id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE CASCADE
            )""";

    // Precio de cada tamano de una pizza o una bebida: una fila por tamano, sin repetir tamano en el mismo producto
    private static final String CREAR_CONFIGURACION = """
            CREATE TABLE IF NOT EXISTS configuracion (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                producto_id BIGINT NOT NULL,
                size ENUM('PEQUENYA', 'MEDIANA', 'GRANDE') NOT NULL,
                precio DECIMAL(10, 2) NOT NULL CHECK (precio > 0),
                UNIQUE (producto_id, size),
                FOREIGN KEY (producto_id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE CASCADE
            )""";

    // Ingredientes de cada producto, sin repetir. Al borrar el producto se borran sus filas;
    // un ingrediente que usa algun producto no se puede borrar (ON DELETE RESTRICT)
    private static final String CREAR_PRODUCTO_INGREDIENTE = """
            CREATE TABLE IF NOT EXISTS producto_ingrediente (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                producto_id BIGINT NOT NULL,
                ingrediente_id BIGINT NOT NULL,
                UNIQUE (producto_id, ingrediente_id),
                FOREIGN KEY (producto_id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY (ingrediente_id) REFERENCES ingrediente (id) ON UPDATE CASCADE ON DELETE RESTRICT
            )""";

    // Si no se indica, el estado es PENDIENTE (DEFAULT). DATETIME(3) guarda tambien los milisegundos de la fecha.
    // El metodo de pago es el unico dato opcional: NULL hasta que se paga el pedido.
    // Un cliente con pedidos no se puede borrar (ON DELETE RESTRICT): sus pedidos son el historial
    private static final String CREAR_PEDIDO = """
            CREATE TABLE IF NOT EXISTS pedido (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                fecha DATETIME(3) NOT NULL,
                estado ENUM('PENDIENTE', 'FINALIZADO', 'ENTREGADO', 'CANCELADO') NOT NULL DEFAULT 'PENDIENTE',
                precio_total DECIMAL(10, 2) NOT NULL DEFAULT 0 CHECK (precio_total >= 0),
                metodo_pago ENUM('TARJETA', 'EFECTIVO') NULL,
                cliente_id BIGINT NOT NULL,
                FOREIGN KEY (cliente_id) REFERENCES cliente (id) ON UPDATE CASCADE ON DELETE RESTRICT
            )""";

    // Tamano (NULL en la pasta) y precio son los del momento de pedirla: se copian, no apuntan a configuracion.
    // Al borrar el pedido se borran sus lineas; un producto que ya se ha pedido no se puede borrar (RESTRICT)
    private static final String CREAR_LINEA_PEDIDO = """
            CREATE TABLE IF NOT EXISTS linea_pedido (
                id BIGINT PRIMARY KEY AUTO_INCREMENT,
                pedido_id BIGINT NOT NULL,
                producto_id BIGINT NOT NULL,
                cantidad INT NOT NULL CHECK (cantidad > 0),
                size ENUM('PEQUENYA', 'MEDIANA', 'GRANDE') NULL,
                precio_unitario DECIMAL(10, 2) NOT NULL CHECK (precio_unitario > 0),
                FOREIGN KEY (pedido_id) REFERENCES pedido (id) ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY (producto_id) REFERENCES producto (id) ON UPDATE CASCADE ON DELETE RESTRICT
            )""";

    // Se crean en este orden: cada tabla despues de las tablas a las que apuntan sus claves foraneas
    private static final List<String> CREAR_TABLAS = List.of(CREAR_CLIENTE, CREAR_INGREDIENTE, CREAR_PRODUCTO,
            CREAR_PIZZA, CREAR_PASTA, CREAR_BEBIDA, CREAR_CONFIGURACION, CREAR_PRODUCTO_INGREDIENTE,
            CREAR_PEDIDO, CREAR_LINEA_PEDIDO);

    // Se borran en el orden contrario: primero las tablas que apuntan a otras
    private static final List<String> BORRAR_TABLAS = List.of(
            "DROP TABLE IF EXISTS linea_pedido",
            "DROP TABLE IF EXISTS pedido",
            "DROP TABLE IF EXISTS producto_ingrediente",
            "DROP TABLE IF EXISTS configuracion",
            "DROP TABLE IF EXISTS bebida",
            "DROP TABLE IF EXISTS pasta",
            "DROP TABLE IF EXISTS pizza",
            "DROP TABLE IF EXISTS producto",
            "DROP TABLE IF EXISTS ingrediente",
            "DROP TABLE IF EXISTS cliente");

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private EsquemaBaseDatos() {
    }

    /**
     * Crea las tablas que falten. Las que ya existen no se tocan ({@code IF NOT EXISTS}),
     * así no se pierden datos.
     *
     * @throws SQLException si falla el acceso a la base de datos
     */
    public static void crearTablas() throws SQLException {
        ejecutar(CREAR_TABLAS);
    }

    /**
     * Borra todas las tablas y las vuelve a crear vacías. Lo usan los tests para que cada uno
     * empiece desde cero.
     *
     * @throws SQLException si falla el acceso a la base de datos
     */
    public static void borrarYCrearTablas() throws SQLException {
        ejecutar(BORRAR_TABLAS);
        crearTablas();
    }

    /**
     * Ejecuta las sentencias en orden. Son fijas, sin datos del usuario: no hace falta {@code PreparedStatement}.
     *
     * @param sentencias sentencias SQL a ejecutar
     * @throws SQLException si falla el acceso a la base de datos
     */
    private static void ejecutar(List<String> sentencias) throws SQLException {
        try (Connection conn = DatabaseConf.getConnection();
             Statement statement = conn.createStatement()) {
            for (String sql : sentencias) {
                statement.executeUpdate(sql);
            }
        }
    }
}
