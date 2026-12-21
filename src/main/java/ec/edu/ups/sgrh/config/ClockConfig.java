package ec.edu.ups.sgrh.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Reloj del sistema en la zona del hotel. Se inyecta para poder fijar la hora en las pruebas.
 */
@Configuration
public class ClockConfig {

    public static final ZoneId ZONA_HOTEL = ZoneId.of("America/Guayaquil");

    @Bean
    public Clock clock() {
        return Clock.system(ZONA_HOTEL);
    }
}
