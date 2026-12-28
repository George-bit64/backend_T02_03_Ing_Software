package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.service.FacturaService;
import ec.edu.ups.sgrh.service.NotificacionCorreoService;
import ec.edu.ups.sgrh.service.ReservaService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.TimeUnit;

/**
 * Tareas en segundo plano (DA-02, RF-13, RF-16).
 */
@Configuration
@EnableScheduling
public class TareasProgramadas {

    private final FacturaService facturaService;
    private final ReservaService reservaService;
    private final NotificacionCorreoService notificacionService;

    public TareasProgramadas(FacturaService facturaService, ReservaService reservaService,
                             NotificacionCorreoService notificacionService) {
        this.facturaService = facturaService;
        this.reservaService = reservaService;
        this.notificacionService = notificacionService;
    }

    /** Reintenta las facturas que el SRI no respondió (RF-19). */
    @Scheduled(initialDelay = FacturaService.MINUTOS_ENTRE_INTENTOS,
            fixedRate = FacturaService.MINUTOS_ENTRE_INTENTOS, timeUnit = TimeUnit.MINUTES)
    public void reintentarFacturas() {
        facturaService.reintentarEnvios();
    }

    /** Marca las reservas sin check-in (RF-16). La primera vez, al arrancar: recupera las ya vencidas. */
    @Scheduled(fixedRate = ReservaService.MINUTOS_ENTRE_REVISIONES_NO_SHOW, timeUnit = TimeUnit.MINUTES)
    public void marcarNoShow() {
        reservaService.marcarNoShow();
    }

    /** Envía las confirmaciones de reserva pendientes (RF-13). */
    @Scheduled(fixedRate = NotificacionCorreoService.MINUTOS_ENTRE_INTENTOS, timeUnit = TimeUnit.MINUTES)
    public void enviarNotificaciones() {
        notificacionService.enviarPendientes();
    }
}
