package local.jornada.config;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import java.time.Clock;

/**
 * Reloj inyectable: la hora de los eventos la pone el servidor y las pruebas la
 * controlan sin esperar tiempo real (spec §2).
 */
@ApplicationScoped
public class ClockProducer {

    @Produces
    @ApplicationScoped
    public Clock systemClock() {
        return Clock.systemUTC();
    }
}
