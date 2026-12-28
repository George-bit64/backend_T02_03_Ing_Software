package ec.edu.ups.sgrh.exception;

/**
 * Mensajes de error comunes, en un solo lugar.
 */
public final class MensajesError {

    /** Mensaje exacto exigido por RF-02 para 401 y 403. */
    public static final String ACCESO_NO_AUTORIZADO = "Acceso no autorizado";
    public static final String ERROR_INTERNO = "Ocurrió un error interno. Intente nuevamente más tarde";
    public static final String RECURSO_NO_ENCONTRADO = "Recurso no encontrado";
    public static final String CUERPO_INVALIDO = "El cuerpo de la solicitud no tiene un formato válido";
    public static final String SOLICITUD_INVALIDA = "La solicitud no es válida";
    public static final String CABECERA_OBLIGATORIA = "La cabecera es obligatoria";
    public static final String FORMATO_NO_ACEPTABLE = "No se puede responder en el formato solicitado";
    public static final String CONTENIDO_DEMASIADO_GRANDE = "El contenido excede el tamaño permitido";
    public static final String VALOR_INVALIDO = "El valor no tiene un formato válido";
    public static final String PARAMETRO_OBLIGATORIO = "El parámetro es obligatorio";
    public static final String METODO_NO_PERMITIDO = "Método HTTP no permitido para este recurso";
    public static final String TIPO_CONTENIDO_NO_SOPORTADO = "Tipo de contenido no soportado";
    public static final String HABITACION_NO_DISPONIBLE = "Habitación no disponible";
    public static final String COMPROBANTE_REPETIDO =
            "Ya existe un gasto de ese proveedor con ese número de comprobante";
    public static final String REGISTRO_SUPERPUESTO = "El registro se superpone con otro existente";
    public static final String REGISTRO_EN_CONFLICTO = "El registro entra en conflicto con datos existentes";

    public static final String OPERACION_SIMULTANEA =
            "Otra operación simultánea usa los mismos datos. Intente nuevamente";

    private MensajesError() {
    }
}
