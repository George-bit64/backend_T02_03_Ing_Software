package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.service.FacturaService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.TimeUnit;

/**
 * Tareas en segundo plano (DA-02).
 */
@Configuration
@EnableScheduling
public class TareasProgramadas {

    private final FacturaService facturaService;

    public TareasProgramadas(FacturaService facturaService) {
        this.facturaService = facturaService;
    }

    /** Reintenta las facturas que el SRI no respondió (RF-19). */
    @Scheduled(initialDelay = FacturaService.MINUTOS_ENTRE_INTENTOS,
            fixedRate = FacturaService.MINUTOS_ENTRE_INTENTOS, timeUnit = TimeUnit.MINUTES)
    public void reintentarFacturas() {
        facturaService.reintentarEnvios();
    }
}
