package local.jornada.attendance;

import io.quarkus.test.Mock;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/** Reloj fijo para pruebas: la hora de los eventos es determinista. */
@Mock
@ApplicationScoped
public class TestClock {

    public static final Instant NOW = Instant.parse("2026-06-15T08:00:00Z");

    @Produces
    @ApplicationScoped
    public Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }
}
