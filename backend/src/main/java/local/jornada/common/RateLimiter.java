package local.jornada.common;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite de frecuencia por clave (IP, dispositivo...) en ventana fija, en memoria.
 * shortcut: vive en un solo nodo; con varias replicas del backend hay que moverlo a
 * PostgreSQL o a un balanceador. Suficiente para una unica instancia (MVP, spec §2).
 */
@ApplicationScoped
public class RateLimiter {

    private record Window(long startMs, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    /** Lanza 429 si la clave supera {@code max} intentos en {@code windowSeconds}. */
    public void check(Clock clock, String key, int max, int windowSeconds) {
        long now = clock.millis();
        Window w = windows.compute(key, (k, old) -> {
            if (old == null || now - old.startMs() >= windowSeconds * 1000L) {
                return new Window(now, 1);
            }
            return new Window(old.startMs(), old.count() + 1);
        });
        if (w.count() > max) {
            throw new ApiException(429, "DEMASIADAS_PETICIONES", "demasiados intentos; espera unos minutos");
        }
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(e -> now - e.getValue().startMs() >= windowSeconds * 1000L);
        }
    }
}
