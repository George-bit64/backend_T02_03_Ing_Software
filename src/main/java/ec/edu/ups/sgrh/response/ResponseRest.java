package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Envoltorio común de todas las respuestas REST (Figura 1 de T02_03).
 * {@code data} y {@code errors} nunca son nulos: si no hay elementos, son listas vacías.
 * Cada módulo define {@code XResponseRest extends ResponseRest<XResponse>}.
 *
 * @param <T> tipo de los datos devueltos
 */
@Schema(description = "Respuesta estándar de la API")
public class ResponseRest<T> {

    @Schema(description = "Datos de la respuesta; lista vacía si hay errores")
    private List<T> data = new ArrayList<>();

    @Schema(description = "Errores de la respuesta; lista vacía si la operación fue exitosa")
    private List<ErrorRest> errors = new ArrayList<>();

    public List<T> getData() {
        return data;
    }

    public void setData(List<T> data) {
        this.data = data == null ? new ArrayList<>() : new ArrayList<>(data);
    }

    public List<ErrorRest> getErrors() {
        return errors;
    }

    public void setErrors(List<ErrorRest> errors) {
        this.errors = errors == null ? new ArrayList<>() : new ArrayList<>(errors);
    }

    public void agregarDato(T dato) {
        this.data.add(dato);
    }

    public void agregarError(ErrorRest error) {
        this.errors.add(error);
    }
}
