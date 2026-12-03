package org.pizzeria.model;

import java.util.Objects;

/**
 * Cliente de la pizzería: la persona que se registra, inicia sesión y hace pedidos.
 * <p>
 * Se guarda en la tabla {@code cliente}. El DNI y el email no se pueden repetir;
 * la dirección y el teléfono son opcionales. El id lo genera MySQL al guardarlo.
 */
public class Cliente {

    private long id;
    private String dni;
    private String nombre;
    private String direccion;
    private String telefono;
    private String email;
    private String password;

    /**
     * Constructor vacío que solo usa Gson al importar pedidos desde JSON.
     * Desde fuera hay que crear el cliente con todos sus datos.
     */
    private Cliente() {

    }

    /**
     * Crea un cliente con todos sus datos.
     *
     * @param id        id en la base de datos (0 si todavía no está guardado)
     * @param dni       DNI del cliente (obligatorio y único)
     * @param nombre    nombre del cliente (obligatorio)
     * @param direccion dirección de entrega (opcional, puede ser {@code null})
     * @param telefono  teléfono de contacto (opcional, puede ser {@code null})
     * @param email     email con el que inicia sesión (obligatorio y único)
     * @param password  contraseña (obligatoria)
     */
    public Cliente(long id, String dni, String nombre, String direccion, String telefono, String email, String password) {
        this.id = id;
        this.dni = dni;
        this.nombre = nombre;
        this.direccion = direccion;
        this.telefono = telefono;
        this.email = email;
        this.password = password;
    }

    /**
     * @return el id del cliente (0 si todavía no está guardado)
     */
    public long getId() {
        return id;
    }

    /**
     * Pone el id que genera MySQL al guardar el cliente. Solo se puede poner una vez:
     * cambiarlo después rompería {@code equals}/{@code hashCode}.
     *
     * @param id id generado por la base de datos
     * @throws IllegalStateException si el cliente ya tenía id
     */
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("El cliente ya tiene el id " + this.id);
        }
        this.id = id;
    }

    /**
     * @return el DNI del cliente
     */
    public String getDni() {
        return dni;
    }

    /**
     * @return el nombre del cliente
     */
    public String getNombre() {
        return nombre;
    }

    /**
     * @return la dirección, o {@code null} si no la indicó
     */
    public String getDireccion() {
        return direccion;
    }

    /**
     * @return el teléfono, o {@code null} si no lo indicó
     */
    public String getTelefono() {
        return telefono;
    }

    /**
     * @return el email con el que inicia sesión
     */
    public String getEmail() {
        return email;
    }

    /**
     * @return la contraseña del cliente
     */
    public String getPassword() {
        return password;
    }

    /**
     * Dos objetos son iguales si tienen el mismo id asignado.
     * Un objeto con id 0 (todavía sin guardar) solo es igual a sí mismo.
     *
     * @param o objeto con el que se compara
     * @return {@code true} si representan la misma fila de la base de datos
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Cliente cliente)) return false;
        // id 0 = todavia sin id asignado: solo es igual a si mismo
        return id != 0 && id == cliente.id;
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
        return id != 0 ? Objects.hash(id) : System.identityHashCode(this);
    }

    /**
     * @return texto con el id, DNI, nombre y email (sin la contraseña)
     */
    @Override
    public String toString() {
        return "Cliente{" +
                "id=" + id +
                ", dni='" + dni + '\'' +
                ", nombre='" + nombre + '\'' +
                ", email='" + email + '\'' +
                '}';
    }
}


