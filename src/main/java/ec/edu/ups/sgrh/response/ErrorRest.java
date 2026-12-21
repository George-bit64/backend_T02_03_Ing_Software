package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Error de una respuesta REST (Figura 1 de T02_03).
 * {@code codigo} es el código HTTP de la respuesta; {@code campo} es nulo cuando el error
 * no corresponde a un campo del request.
 */
@Schema(description = "Error devuelto por la API")
public class ErrorRest {

    @Schema(description = "Código HTTP del error", example = "400")
    private int codigo;

    @Schema(description = "Mensaje en español para el usuario", example = "El campo es obligatorio")
    private String mensaje;

    @Schema(description = "Campo del request que causó el error; nulo si no aplica",
            example = "identificacion", nullable = true)
    private String campo;

    public ErrorRest() {
    }

    public ErrorRest(int codigo, String mensaje, String campo) {
        this.codigo = codigo;
        this.mensaje = mensaje;
        this.campo = campo;
    }

    public ErrorRest(int codigo, String mensaje) {
        this(codigo, mensaje, null);
    }

    public int getCodigo() {
        return codigo;
    }

    public void setCodigo(int codigo) {
        this.codigo = codigo;
    }

    public String getMensaje() {
        return mensaje;
    }

    public void setMensaje(String mensaje) {
        this.mensaje = mensaje;
    }

    public String getCampo() {
        return campo;
    }

    public void setCampo(String campo) {
        this.campo = campo;
    }
}
