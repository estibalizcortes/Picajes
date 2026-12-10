package local.jornada.common;

import java.util.List;

/** Respuesta paginada (spec §11): por defecto 25, maximo 100. */
public record Page<T>(List<T> items, int page, int size, long total) {

    public static final int DEFAULT_SIZE = 25;
    public static final int MAX_SIZE = 100;

    public static int clampSize(Integer requested) {
        if (requested == null || requested < 1) {
            return DEFAULT_SIZE;
        }
        return Math.min(requested, MAX_SIZE);
    }

    public static int clampPage(Integer requested) {
        return requested == null || requested < 0 ? 0 : requested;
    }
}
