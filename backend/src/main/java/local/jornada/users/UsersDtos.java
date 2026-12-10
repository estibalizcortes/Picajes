package local.jornada.users;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import local.jornada.authz.RoleCode;
import local.jornada.authz.ScopeType;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class UsersDtos {

    private UsersDtos() {
    }

    /** La contrasena temporal se devuelve UNA vez y no se guarda en claro en ningun sitio. */
    public record AccountCreated(UUID membershipId, String username, String temporaryPassword) {
    }

    public record CredentialReset(String temporaryPassword) {
    }

    public record RoleView(UUID id, String role, String scopeType, UUID scopeId,
                           LocalDate validFrom, LocalDate validToExcl) {
    }

    public record UserView(UUID membershipId, String username, UUID employeeId, String employeeName,
                           String status, List<RoleView> roles) {
    }

    public record WorkerAccount(@Email @Size(max = 160) String email) {
    }

    public record InviteUser(@NotBlank @Size(max = 120) String displayName,
                             @Email @Size(max = 160) String email,
                             @NotNull RoleCode role, @NotNull ScopeType scopeType, UUID scopeId,
                             LocalDate validFrom, LocalDate validToExcl, UUID employeeId) {
    }

    public record RoleGrant(@NotNull RoleCode role, @NotNull ScopeType scopeType, UUID scopeId,
                            LocalDate validFrom, LocalDate validToExcl) {
    }
}
