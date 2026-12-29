package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.service.FacturaService;
import ec.edu.ups.sgrh.service.NotificacionCorreoService;
import ec.edu.ups.sgrh.service.ReservaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** Qué ejecuta cada tarea y cada cuánto (RF-13, RF-16, RF-19). */
class TareasProgramadasTest {

    private final FacturaService facturas = mock(FacturaService.class);
    private final ReservaService reservas = mock(ReservaService.class);
    private final NotificacionCorreoService notificaciones = mock(NotificacionCorreoService.class);
    private final TareasProgramadas tareas = new TareasProgramadas(facturas, reservas, notificaciones);

    @Test
    void reintentarFacturasSoloLlamaASuServicio() {
        tareas.reintentarFacturas();
        verify(facturas).reintentarEnvios();
        verifyNoMoreInteractions(facturas);
        verifyNoInteractions(reservas, notificaciones);
    }

    @Test
    void marcarNoShowSoloLlamaASuServicio() {
        tareas.marcarNoShow();
        verify(reservas).marcarNoShow();
        verifyNoMoreInteractions(reservas);
        verifyNoInteractions(facturas, notificaciones);
    }

    @Test
    void enviarNotificacionesSoloLlamaASuServicio() {
        tareas.enviarNotificaciones();
        verify(notificaciones).enviarPendientes();
        verifyNoMoreInteractions(notificaciones);
        verifyNoInteractions(facturas, reservas);
    }

    /**
     * Facturas cada 10 minutos, No-show cada 5 y correos cada minuto. Una espera inicial de -1 significa que
     * la tarea también se ejecuta al arrancar.
     */
    @ParameterizedTest
    @CsvSource({"reintentarFacturas, 10, 10", "marcarNoShow, 5, -1", "enviarNotificaciones, 1, -1"})
    void cadaTareaTieneSuFrecuencia(String metodo, long minutos, long esperaInicial) throws NoSuchMethodException {
        Scheduled programada = TareasProgramadas.class.getMethod(metodo).getAnnotation(Scheduled.class);
        assertThat(Duration.of(programada.fixedRate(), programada.timeUnit().toChronoUnit()))
                .isEqualTo(Duration.ofMinutes(minutos));
        assertThat(programada.initialDelay()).isEqualTo(esperaInicial);
    }
}
