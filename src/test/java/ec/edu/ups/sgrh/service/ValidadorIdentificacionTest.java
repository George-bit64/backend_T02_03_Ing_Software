package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidadorIdentificacionTest {

    @ParameterizedTest
    @CsvSource({
            "CEDULA, 0102030400",
            "CEDULA, 1710034065",
            "RUC, 0102030400001",
            "RUC, 1710034065002",
            // Sociedad privada: caso ficticio, residuo 0 y uno público de referencia.
            "RUC, 0190001237001",
            "RUC, 0190003000001",
            "RUC, 1790016919001",
            // Entidad pública: caso ficticio y uno público de referencia.
            "RUC, 0160001240001",
            "RUC, 1760001550001",
            "PASAPORTE, AB123456",
            "PASAPORTE, 123456789"
    })
    void aceptaIdentificacionesValidas(TipoIdentificacion tipo, String valor) {
        assertTrue(ValidadorIdentificacion.esValida(tipo, valor));
    }

    @ParameterizedTest
    @CsvSource({
            // Cédula: verificador, provincia, tercer dígito, longitud y letras.
            "CEDULA, 0102030405",
            "CEDULA, 0002030401",
            "CEDULA, 2502030400",
            "CEDULA, 0162030400",
            "CEDULA, 010203040",
            "CEDULA, 0102030400001",
            "CEDULA, 01020304A0",
            // RUC de persona natural: verificador y establecimiento 000.
            "RUC, 0102030405001",
            "RUC, 0102030400000",
            "RUC, 0102030400",
            // RUC de sociedad privada: verificador, residuo 1 y establecimiento 000.
            "RUC, 0190001238001",
            "RUC, 0190001130001",
            "RUC, 0190001131001",
            "RUC, 0190001237000",
            // RUC de entidad pública: verificador y establecimiento 0000.
            "RUC, 0160001250001",
            "RUC, 0160001240000",
            // Tercer dígito sin tipo de contribuyente, y provincia inexistente.
            "RUC, 0170001237001",
            "RUC, 0180001237001",
            "RUC, 9990001237001",
            "PASAPORTE, AB-123",
            "PASAPORTE, 'AB 123'",
            "PASAPORTE, ''"
    })
    void rechazaIdentificacionesInvalidas(TipoIdentificacion tipo, String valor) {
        assertFalse(ValidadorIdentificacion.esValida(tipo, valor));
    }

    @Test
    void cadaCuerpoDeCedulaTieneUnSoloVerificador() {
        long validas = java.util.stream.IntStream.range(0, 10)
                .filter(d -> ValidadorIdentificacion.esValida(TipoIdentificacion.CEDULA, "171003406" + d)).count();
        assertEquals(1, validas);
    }

    @Test
    void normalizaEspaciosYMayusculasDelPasaporte() {
        assertEquals("AB123", ValidadorIdentificacion.normalizar(TipoIdentificacion.PASAPORTE, " ab123 "));
        assertEquals("0102030400", ValidadorIdentificacion.normalizar(TipoIdentificacion.CEDULA, " 0102030400 "));
    }

    /** Todas tienen el verificador correcto: solo decide la provincia (01 a 24, o 30 para el exterior). */
    @ParameterizedTest
    @CsvSource({
            "0002030401, false",
            "0102030400, true",
            "2402030403, true",
            "2502030402, false",
            "2902030408, false",
            "3002030405, true",
            "3102030404, false"
    })
    void limitesDeLaProvincia(String cedula, boolean valida) {
        assertThat(ValidadorIdentificacion.esValida(TipoIdentificacion.CEDULA, cedula)).isEqualTo(valida);
    }

    @ParameterizedTest
    @CsvSource({
            "CEDULA,    0102030405,    La cédula no es válida",
            "RUC,       0102030400000, El RUC no es válido",
            "PASAPORTE, AB-123,        El pasaporte solo admite letras y números"
    })
    void validarInformaElCampoYElMensajeDeCadaTipo(TipoIdentificacion tipo, String valor, String mensaje) {
        assertThatExceptionOfType(ReglaNegocioException.class)
                .isThrownBy(() -> ValidadorIdentificacion.validar(tipo, valor, "huesped.identificacion"))
                .withMessage(mensaje)
                .satisfies(ex -> assertThat(ex.getCampo()).isEqualTo("huesped.identificacion"));
    }

    @Test
    void validarDevuelveLaIdentificacionNormalizada() {
        assertThat(ValidadorIdentificacion.validar(TipoIdentificacion.PASAPORTE, " ab123 ", "x")).isEqualTo("AB123");
    }
}
