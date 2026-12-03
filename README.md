# Backend Pizzería

Backend en Java 21 de una pizzería: clientes, catálogo de productos (pizzas, pastas y bebidas),
ingredientes y pedidos. Los datos se guardan en MySQL con JDBC y se pueden importar y exportar
en CSV (ingredientes) y JSON (productos y pedidos).

Cada clase y cada método del código tiene su Javadoc. Este documento explica cómo encajan las piezas.

## Requisitos

- Java 21 y Maven.
- MySQL en `localhost:3306` con un esquema llamado `pizzeria-jdbc` (usuario `root`, contraseña `root`;
  se cambia en `DatabaseConf`).

Las tablas se crean con `EsquemaBaseDatos.crearTablas()`. Los tests las borran y las vuelven a crear
antes de cada test, así que **no los lances contra una base de datos con datos que quieras conservar**.

```bash
mvn test
```

## Estructura

```
org.pizzeria
├── model            Clases del dominio y sus reglas
│   ├── Cliente, Pagable, PagoConTarjeta, PagoEnEfectivo
│   ├── pedido       Pedido, LineaPedido, EstadoPedido
│   └── product      Producto (abstracta), Pizza, Pasta, Bebida, Ingrediente, Size
├── controller       Casos de uso: ClienteController, IngredienteController,
│   │                ProductoController, PedidoController
│   └── dao          Interfaces de acceso a datos (Dao<T>, ClienteDao, ...)
│       └── impl     Implementaciones JDBC (singletons) y JdbcUtils
├── exception        Excepciones de negocio (ClienteNoEncontradoException, ...)
└── utils            Conexión a MySQL, creación de tablas e importación/exportación
```

## Flujo general

Todas las operaciones siguen el mismo camino por capas:

```
Quien llama ──► Controller ──► Modelo (reglas) ──► DAO (interfaz) ──► JDBC ──► MySQL
```

1. **Controlador**: recibe la petición, valida los datos y comprueba las reglas que necesitan consultar
   la base de datos (por ejemplo, que no se repita el email). Si algo falla lanza una excepción de
   `exception` o una `IllegalArgumentException`.
2. **Modelo**: los objetos contienen sus propias reglas. Por ejemplo, `Pedido` sabe que solo se pueden
   añadir líneas si está `PENDIENTE`, y `Pizza` sabe en qué tamaños se vende.
3. **DAO**: el controlador solo conoce las interfaces (`ClienteDao`, `PedidoDao`...). Las clases de
   `dao.impl` traducen cada operación a SQL con `PreparedStatement` (los datos van siempre como `?`,
   nunca pegados al SQL, para evitar la inyección SQL).
4. **Transacciones**: cuando una operación necesita varias sentencias (por ejemplo, guardar un pedido y
   sus líneas) se usa `DatabaseConf.enTransaccion`: o se guarda todo o no se guarda nada.

## Flujo de un pedido

```
             addLineaPedido               finalizarPedido               entregarPedido
(sin pedido) ──────────────► PENDIENTE ─────────────────► FINALIZADO ────────────────► ENTREGADO
                               │  (addLineaPedido / quitarLineaPedido
                               │   mientras siga PENDIENTE)
                               │ cancelarPedido
                               ▼
                             CANCELADO
```

1. **Añadir al carrito** (`PedidoController.addLineaPedido`): se busca el cliente y el producto, se crea
   la línea con el precio actual del tamaño elegido y se añade al pedido pendiente del cliente. Si no
   tiene ninguno, se crea uno nuevo y el DAO lo guarda junto con la línea (nunca queda un pedido vacío).
2. **Quitar del carrito** (`quitarLineaPedido`): se borra la línea y se resta su subtotal del total.
3. **Pagar** (`finalizarPedido`): se cobra el total con tarjeta o en efectivo y el pedido pasa a
   `FINALIZADO`, guardando el método de pago.
4. **Cancelar** (`cancelarPedido`): el pedido pendiente pasa a `CANCELADO`.
5. **Entregar** (`entregarPedido`): solo un pedido pagado pasa a `ENTREGADO`.
6. **Borrar** (`eliminarPedido`): solo pedidos pendientes o cancelados; los pagados se conservan.

Cada línea guarda el precio del momento en que se pidió: si después cambia el precio en el catálogo,
el total del pedido no cambia.

## Base de datos

| Tabla                  | Contenido                                                      |
|------------------------|----------------------------------------------------------------|
| `cliente`              | Clientes (DNI y email únicos)                                  |
| `ingrediente`          | Ingredientes con su stock (nombre único)                       |
| `producto`             | Datos comunes de todos los productos (nombre único)            |
| `pizza`, `pasta`, `bebida` | Datos propios de cada tipo, con el mismo id que `producto` (herencia *Joined*) |
| `configuracion`        | Precio de cada tamaño de una pizza o bebida                    |
| `producto_ingrediente` | Ingredientes de cada producto                                  |
| `pedido`               | Pedidos: fecha, estado, total, método de pago y cliente        |
| `linea_pedido`         | Líneas de cada pedido: producto, cantidad, tamaño y precio     |

Las claves foráneas protegen los datos: no se puede borrar un cliente con pedidos, un ingrediente que
usa algún producto ni un producto que ya se ha pedido (`ON DELETE RESTRICT`). Al borrar un producto o
un pedido se borran también sus filas dependientes (`ON DELETE CASCADE`).

## Importar y exportar

| Qué          | Formato | Librería | Clase                 | Fichero por defecto |
|--------------|---------|----------|-----------------------|---------------------|
| Ingredientes | CSV `;` | OpenCSV  | `IngredienteCsvUtils` | `ingredientes.csv`  |
| Productos    | JSON    | Jackson  | `ProductoJsonUtils`   | `productos.json`    |
| Pedidos      | JSON    | Gson     | `PedidoGsonUtils`     | `pedidos.json`      |

Al importar se valida todo el fichero: si un solo elemento no es válido, se rechaza entero con una
`IOException` que dice cuál falla y por qué. Importar solo lee los objetos; no los guarda en la base de datos.
