package local.jornada.attendance;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Comando de fichaje. La hora NO viaja en la peticion: la pone el servidor.
 * {@code employeeId} solo puede ser el propio en el canal WEB; en QUIOSCO lo
 * aporta el dispositivo autenticado tras validar el PIN.
 */
public record PunchRequest(@NotNull UUID employeeId,
                           @NotNull UUID centerId,
                           @NotNull PunchAction action,
                           @NotNull UUID idempotencyKey,
                           @NotNull PunchSource source) {

    public enum PunchSource {
        WEB, QUIOSCO
    }
}
