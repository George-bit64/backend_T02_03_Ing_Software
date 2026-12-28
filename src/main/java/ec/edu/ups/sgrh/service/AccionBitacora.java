package ec.edu.ups.sgrh.service;

/**
 * Acciones que se registran en la bitácora (RNF-06).
 */
public final class AccionBitacora {

    public static final String CREAR = "CREAR";
    public static final String MODIFICAR = "MODIFICAR";
    public static final String ELIMINAR = "ELIMINAR";
    public static final String ACTIVAR = "ACTIVAR";
    public static final String DESACTIVAR = "DESACTIVAR";
    public static final String INICIAR_MANTENIMIENTO = "INICIAR_MANTENIMIENTO";
    public static final String TERMINAR_MANTENIMIENTO = "TERMINAR_MANTENIMIENTO";
    /** Una reserva pasa a CONFIRMADA por sus pagos (RN-04). */
    public static final String CONFIRMAR = "CONFIRMAR";
    public static final String CANCELAR = "CANCELAR";
    /** Cancelación con la penalidad condonada por el Gerente o el Administrador (P-14). */
    public static final String CANCELAR_SIN_PENALIDAD = "CANCELAR_SIN_PENALIDAD";
    /** Sin check-in dentro del plazo (RF-16); lo firma el usuario sistema (P-10). */
    public static final String NO_SHOW = "NO_SHOW";
    public static final String CHECK_IN = "CHECK_IN";
    public static final String CHECK_OUT = "CHECK_OUT";
    public static final String TERMINAR_LIMPIEZA = "TERMINAR_LIMPIEZA";
    /** Resultados del envío de una factura o nota de crédito al SRI (RF-19, RF-22). */
    public static final String AUTORIZAR = "AUTORIZAR";
    public static final String RECHAZAR = "RECHAZAR";
    public static final String DEJAR_PENDIENTE_ENVIO = "DEJAR_PENDIENTE_ENVIO";
    /** Se agotaron los intentos de envío de una factura (24 horas) o de un correo (60 intentos). */
    public static final String AGOTAR_ENVIO = "AGOTAR_ENVIO";
    /** El SRI autorizó la nota de crédito de una factura (RF-22). */
    public static final String ANULAR = "ANULAR";
    public static final String REENVIAR = "REENVIAR";
    /** El servidor de correo aceptó una confirmación (RF-13). */
    public static final String ENVIAR = "ENVIAR";
    /** Confirmación sin enviar porque la reserva ya estaba CANCELADA o NO_SHOW (RF-13). */
    public static final String DESCARTAR = "DESCARTAR";
    public static final String DESBLOQUEAR = "DESBLOQUEAR";
    /** Bloqueo automático tras 5 intentos fallidos; lo firma el usuario sistema (P-10). */
    public static final String BLOQUEAR = "BLOQUEAR";

    private AccionBitacora() {
    }
}
