package org.pizzeria.utils;

import com.opencsv.bean.CsvToBean;
import com.opencsv.bean.CsvToBeanBuilder;
import com.opencsv.bean.StatefulBeanToCsv;
import com.opencsv.bean.StatefulBeanToCsvBuilder;
import com.opencsv.exceptions.CsvDataTypeMismatchException;
import com.opencsv.exceptions.CsvException;
import com.opencsv.exceptions.CsvRequiredFieldEmptyException;
import org.pizzeria.model.product.Ingrediente;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Importa y exporta ingredientes en CSV con OpenCSV.
 * <p>
 * El fichero usa {@code ;} como separador y UTF-8, con las columnas "Nombre" y "Stock disponible".
 */
public final class IngredienteCsvUtils {
    public static final String FICHERO_INGREDIENTES = "ingredientes.csv";

    private static final char SEPARADOR = ';';

    /**
     * Clase de utilidades: no se crean objetos.
     */
    private IngredienteCsvUtils() {
    }

    /**
     * Escribe los ingredientes en el fichero por defecto {@value #FICHERO_INGREDIENTES}.
     *
     * @param ingredientes ingredientes a exportar
     * @throws IOException si no se puede escribir el fichero
     */
    public static void exportarIngredientes(List<Ingrediente> ingredientes) throws IOException {
        exportarIngredientes(ingredientes, Path.of(FICHERO_INGREDIENTES));
    }

    /**
     * Escribe los ingredientes en un fichero CSV.
     *
     * @param ingredientes ingredientes a exportar
     * @param ruta         fichero de destino (se sobrescribe)
     * @throws IOException si no se puede escribir el fichero
     * @throws NullPointerException si la lista o la ruta son {@code null}
     */
    public static void exportarIngredientes(List<Ingrediente> ingredientes, Path ruta) throws IOException {
        Objects.requireNonNull(ingredientes, "La lista de ingredientes no puede ser null");
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        try (Writer writer = Files.newBufferedWriter(ruta, StandardCharsets.UTF_8)) {
            StatefulBeanToCsv<Ingrediente> csv = new StatefulBeanToCsvBuilder<Ingrediente>(writer)
                    .withSeparator(SEPARADOR)
                    .build();
            csv.write(ingredientes);
        } catch (CsvDataTypeMismatchException | CsvRequiredFieldEmptyException e) {
            throw new IOException("No se han podido exportar los ingredientes a " + ruta, e);
        }
    }

    /**
     * Lee los ingredientes del fichero por defecto {@value #FICHERO_INGREDIENTES}.
     *
     * @return los ingredientes leídos
     * @throws IOException si no se puede leer o no es un CSV válido
     */
    public static List<Ingrediente> importarIngredientes() throws IOException {
        return importarIngredientes(Path.of(FICHERO_INGREDIENTES));
    }

    /**
     * Lee los ingredientes de un fichero CSV. OpenCSV no lanza excepciones por cada línea: guarda los
     * errores y, si hay alguno, se rechaza el fichero entero.
     *
     * @param ruta fichero a leer
     * @return los ingredientes leídos
     * @throws IOException si no se puede leer o alguna línea no es válida
     * @throws NullPointerException si la ruta es {@code null}
     */
    public static List<Ingrediente> importarIngredientes(Path ruta) throws IOException {
        Objects.requireNonNull(ruta, "La ruta no puede ser null");
        try (Reader reader = Files.newBufferedReader(ruta, StandardCharsets.UTF_8)) {
            // Sin lanzar excepciones: OpenCSV guarda el error de cada linea en vez de imprimir su traza por consola
            CsvToBean<Ingrediente> csv = new CsvToBeanBuilder<Ingrediente>(reader)
                    .withType(Ingrediente.class)
                    .withSeparator(SEPARADOR)
                    .withThrowExceptions(false)
                    .build();
            List<Ingrediente> ingredientes = leer(csv, ruta);
            comprobarSinErrores(csv.getCapturedExceptions(), ruta);
            return ingredientes;
        }
    }

    /**
     * Lee el CSV. OpenCSV envuelve en {@code RuntimeException} los fallos al leer el fichero (por ejemplo,
     * unas comillas sin cerrar): solo esos se convierten en {@code IOException}; un error de programación
     * no se disfraza de "CSV no válido".
     *
     * @param csv  lector de OpenCSV ya configurado
     * @param ruta fichero, para el mensaje de error
     * @return los ingredientes leídos
     * @throws IOException si el fichero no tiene un formato CSV válido
     */
    private static List<Ingrediente> leer(CsvToBean<Ingrediente> csv, Path ruta) throws IOException {
        try {
            return csv.parse();
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException causa) {
                throw new IOException("El fichero " + ruta + " no tiene un formato CSV valido: " + causa.getMessage(), causa);
            }
            throw e;
        }
    }

    /**
     * Si una sola línea no es válida se rechaza el fichero entero, diciendo cuál falla y por qué.
     *
     * @param errores errores que guardó OpenCSV
     * @param ruta    fichero, para el mensaje de error
     * @throws IOException con la primera línea incorrecta, si hay errores
     */
    private static void comprobarSinErrores(List<CsvException> errores, Path ruta) throws IOException {
        if (!errores.isEmpty()) {
            CsvException primero = errores.get(0);
            throw new IOException("El fichero " + ruta + " no tiene un formato CSV valido (linea "
                    + primero.getLineNumber() + ": " + primero.getMessage() + ")", primero);
        }
    }
}
