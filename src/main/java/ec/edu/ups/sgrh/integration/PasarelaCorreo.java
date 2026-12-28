package ec.edu.ups.sgrh.integration;

/**
 * Puerto hacia el servidor de correo (IE-04, DA-02).
 */
public interface PasarelaCorreo {

    /**
     * Entrega el mensaje al servidor. Cualquier excepción significa que no se envió; su mensaje puede
     * incluir la dirección del cliente, así que quien llama no debe escribirlo en el log (RNF-07).
     */
    void enviar(MensajeCorreo mensaje);
}
