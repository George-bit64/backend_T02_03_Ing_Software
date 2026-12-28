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
    /** Resultados del envío de una factura al SRI (RF-19). */
    public static final String AUTORIZAR = "AUTORIZAR";
    public static final String RECHAZAR = "RECHAZAR";
    public static final String DEJAR_PENDIENTE_ENVIO = "DEJAR_PENDIENTE_ENVIO";
    /** 24 horas sin respuesta del SRI. */
    public static final String AGOTAR_ENVIO = "AGOTAR_ENVIO";
    public static final String REENVIAR = "REENVIAR";
    public static final String DESBLOQUEAR = "DESBLOQUEAR";
    /** Bloqueo automático tras 5 intentos fallidos; lo firma el usuario sistema (P-10). */
    public static final String BLOQUEAR = "BLOQUEAR";

    private AccionBitacora() {
    }
}
