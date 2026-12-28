package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Tarifa;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculadoraEstadiaTest {

    private static final LocalDate HOY = LocalDate.of(2027, 7, 10);

    private static Tarifa tarifa(int inicio, int fin, String precio) {
        Tarifa t = new Tarifa();
        t.setFechaInicio(LocalDate.of(2027, 7, inicio));
        t.setFechaFin(LocalDate.of(2027, 7, fin));
        t.setPrecioNoche(new BigDecimal(precio));
        return t;
    }

    private static LocalDate julio(int dia) {
        return LocalDate.of(2027, 7, dia);
    }

    @Test
    void fechasSegunRn02() {
        assertDoesNotThrow(() -> CalculadoraEstadia.validarFechas(HOY, HOY.plusDays(1), HOY, "a", "b"));
        assertEquals("a", assertThrows(ReglaNegocioException.class, () -> CalculadoraEstadia
                .validarFechas(HOY.minusDays(1), HOY.plusDays(1), HOY, "a", "b")).getCampo());
        for (LocalDate salida : List.of(HOY, HOY.minusDays(1))) {
            assertEquals("b", assertThrows(ReglaNegocioException.class, () -> CalculadoraEstadia
                    .validarFechas(HOY, salida, HOY, "a", "b")).getCampo());
        }
    }

    @Test
    void cadaNocheUsaLaTarifaDeSuFechaYLaSalidaNoCuenta() {
        var precios = CalculadoraEstadia.preciosPorNoche(
                List.of(tarifa(1, 11, "80.00"), tarifa(12, 31, "100.00")), julio(10), julio(14));

        assertEquals(List.of(julio(10), julio(11), julio(12), julio(13)), List.copyOf(precios.keySet()));
        assertEquals(List.of("80.00", "80.00", "100.00", "100.00"),
                precios.values().stream().map(BigDecimal::toString).toList());
        assertTrue(CalculadoraEstadia.estaCompleta(precios, julio(14)));
    }

    @Test
    void faltaTarifaAlInicioEnMedioOAlFinal() {
        assertEquals(0, CalculadoraEstadia.preciosPorNoche(List.of(tarifa(11, 31, "80")), julio(10), julio(12))
                .size());
        var hueco = CalculadoraEstadia.preciosPorNoche(
                List.of(tarifa(1, 10, "80"), tarifa(12, 31, "80")), julio(10), julio(14));
        assertEquals(1, hueco.size());
        assertFalse(CalculadoraEstadia.estaCompleta(hueco, julio(14)));
        var corta = CalculadoraEstadia.preciosPorNoche(List.of(tarifa(1, 12, "80")), julio(10), julio(14));
        assertFalse(CalculadoraEstadia.estaCompleta(corta, julio(14)));
        assertFalse(CalculadoraEstadia.estaCompleta(
                CalculadoraEstadia.preciosPorNoche(List.of(), julio(10), julio(12)), julio(12)));
    }

    @ParameterizedTest
    @CsvSource({
            "100.00, 15.00, 15.00, 115.00",
            // 0.045 sube a 0.05 (HALF_UP); con HALF_EVEN quedaría en 0.04.
            "0.30, 15.00, 0.05, 0.35",
            "85.55, 12.50, 10.69, 96.24",
            "100.00, 0.00, 0.00, 100.00"
    })
    void ivaConRedondeoHalfUp(String precio, String porcentaje, String iva, String total) {
        var i = CalculadoraEstadia.importes(List.of(new BigDecimal(precio)), new BigDecimal(porcentaje));
        assertEquals(new BigDecimal(iva), i.iva());
        assertEquals(new BigDecimal(total), i.total());
    }
}
