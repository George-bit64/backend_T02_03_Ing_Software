package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.TipoIdentificacion;

import java.util.Locale;

/**
 * Validación de cédula, RUC y pasaporte (RF-05). Es independiente del cliente para poder
 * reutilizarla con otras personas.
 */
public final class ValidadorIdentificacion {

    /** Pesos del RUC de sociedad privada; el dígito verificador es el décimo. */
    private static final int[] PESOS_PRIVADA = {4, 3, 2, 7, 6, 5, 4, 3, 2};
    /** Pesos del RUC de entidad pública; el dígito verificador es el noveno. */
    private static final int[] PESOS_PUBLICA = {3, 2, 7, 6, 5, 4, 3, 2};

    private ValidadorIdentificacion() {
    }

    /** Forma en que se guarda y se compara: sin espacios alrededor y, si es pasaporte, en mayúsculas. */
    public static String normalizar(TipoIdentificacion tipo, String identificacion) {
        String valor = identificacion.strip();
        return tipo == TipoIdentificacion.PASAPORTE ? valor.toUpperCase(Locale.ROOT) : valor;
    }

    /**
     * Normaliza la identificación y comprueba que sea válida.
     *
     * @param campo campo que se informa si no lo es
     */
    static String validar(TipoIdentificacion tipo, String identificacion, String campo) {
        String normalizada = normalizar(tipo, identificacion);
        if (!esValida(tipo, normalizada)) {
            throw new ReglaNegocioException(switch (tipo) {
                case CEDULA -> "La cédula no es válida";
                case RUC -> "El RUC no es válido";
                case PASAPORTE -> "El pasaporte solo admite letras y números";
            }, campo);
        }
        return normalizada;
    }

    /** Comprueba una identificación ya normalizada. */
    public static boolean esValida(TipoIdentificacion tipo, String identificacion) {
        return switch (tipo) {
            case CEDULA -> esCedula(identificacion);
            case RUC -> esRuc(identificacion);
            case PASAPORTE -> identificacion.matches("[A-Z0-9]+");
        };
    }

    /** 10 dígitos, provincia válida, tercer dígito menor que 6 y verificador en módulo 10. */
    private static boolean esCedula(String valor) {
        if (!valor.matches("[0-9]{10}") || !provinciaValida(valor) || digito(valor, 2) > 5) {
            return false;
        }
        int suma = 0;
        for (int i = 0; i < 9; i++) {
            int producto = digito(valor, i) * (i % 2 == 0 ? 2 : 1);
            suma += producto > 9 ? producto - 9 : producto;
        }
        return (10 - suma % 10) % 10 == digito(valor, 9);
    }

    /** 13 dígitos; el tercero distingue persona natural (0 a 5), entidad pública (6) y sociedad privada (9). */
    private static boolean esRuc(String valor) {
        if (!valor.matches("[0-9]{13}") || !provinciaValida(valor)) {
            return false;
        }
        return switch (digito(valor, 2)) {
            case 0, 1, 2, 3, 4, 5 -> esCedula(valor.substring(0, 10)) && !valor.endsWith("000");
            case 6 -> cumpleModulo11(valor, PESOS_PUBLICA) && !valor.endsWith("0000");
            case 9 -> cumpleModulo11(valor, PESOS_PRIVADA) && !valor.endsWith("000");
            default -> false;
        };
    }

    /** El dígito verificador es el que sigue a los dígitos ponderados. */
    private static boolean cumpleModulo11(String valor, int[] pesos) {
        int suma = 0;
        for (int i = 0; i < pesos.length; i++) {
            suma += digito(valor, i) * pesos[i];
        }
        // Con residuo 1 el verificador sería 10, que no cabe en un dígito: nunca coincide.
        int verificador = (11 - suma % 11) % 11;
        return verificador == digito(valor, pesos.length);
    }

    /** Provincias 01 a 24, y 30 para personas registradas en el exterior. */
    private static boolean provinciaValida(String valor) {
        int provincia = Integer.parseInt(valor.substring(0, 2));
        return (provincia >= 1 && provincia <= 24) || provincia == 30;
    }

    private static int digito(String valor, int posicion) {
        return valor.charAt(posicion) - '0';
    }
}
