package ec.edu.ups.sgrh.integration;

/**
 * Puerto hacia el SRI (DA-02). No incluye {@code consultarAutorizacion(clave)} de T02_02 porque la
 * factura no guarda clave de acceso (P-09). Un adaptador real debe usar un tiempo de espera corto.
 */
public interface PasarelaSRI {

    /** Envía un comprobante firmado. Una excepción equivale a {@code SIN_RESPUESTA}. */
    RespuestaSRI enviar(String xmlFirmado);
}
