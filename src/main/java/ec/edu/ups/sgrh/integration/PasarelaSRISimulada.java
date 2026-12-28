package ec.edu.ups.sgrh.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SRI simulado (P-09): no se conecta a ningún servicio y sus autorizaciones no tienen validez
 * tributaria. El resultado se elige con {@code sgrh.sri.simulado}.
 */
@Component
public class PasarelaSRISimulada implements PasarelaSRI {

    public enum Modo {
        AUTORIZA,
        RECHAZA,
        NO_RESPONDE
    }

    static final String PREFIJO_AUTORIZACION = "SIMULADO-";
    /** El número de autorización del SRI tiene 49 caracteres, igual que la columna. */
    private static final int LONGITUD_AUTORIZACION = 49;

    private final Modo modo;

    public PasarelaSRISimulada(@Value("${sgrh.sri.simulado:AUTORIZA}") Modo modo) {
        this.modo = modo;
    }

    @Override
    public RespuestaSRI enviar(String xmlFirmado) {
        return switch (modo) {
            case AUTORIZA -> RespuestaSRI.autorizada(autorizacion(xmlFirmado));
            case RECHAZA -> RespuestaSRI.rechazada("Rechazo simulado: el SRI no recibió este comprobante");
            case NO_RESPONDE -> RespuestaSRI.sinRespuesta();
        };
    }

    /** El mismo comprobante recibe siempre el mismo número, también si se reenvía. */
    private static String autorizacion(String xml) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256").digest(xml.getBytes(StandardCharsets.UTF_8));
            return (PREFIJO_AUTORIZACION + HexFormat.of().withUpperCase().formatHex(resumen))
                    .substring(0, LONGITUD_AUTORIZACION);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
