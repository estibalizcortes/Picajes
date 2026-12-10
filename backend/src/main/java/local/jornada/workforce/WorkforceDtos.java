package local.jornada.workforce;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTO especificos de la API: nunca se exponen entidades ni se aceptan campos extra. */
public final class WorkforceDtos {

    private WorkforceDtos() {
    }

    public static final String CODE_PATTERN = "[A-Za-z0-9._-]{1,32}";

    public record CenterView(UUID id, String code, String name, String tz, String status) {
    }

    public record CenterCreate(@NotBlank @Pattern(regexp = CODE_PATTERN) String code,
                               @NotBlank @Size(max = 120) String name,
                               @NotBlank @Size(max = 64) String tz) {
    }

    public record CenterUpdate(@NotBlank @Size(max = 120) String name,
                               @NotBlank @Size(max = 64) String tz) {
    }

    public record TeamView(UUID id, UUID centerId, String centerName, String name, String status) {
    }

    public record TeamCreate(@NotNull UUID centerId, @NotBlank @Size(max = 120) String name) {
    }

    public record EmployeeSummary(UUID id, String code, String displayName, String status,
                                  UUID centerId, String centerName, UUID teamId, String teamName,
                                  boolean hasAccount) {
    }

    public record EmploymentPeriodView(UUID id, LocalDate startDate, LocalDate endDateExcl,
                                       String endReason) {
    }

    public record EmployeeDetail(EmployeeSummary summary, Integer weeklyMinutes, String modality,
                                 List<EmploymentPeriodView> periods) {
    }

    public record EmployeeCreate(@NotBlank @Pattern(regexp = CODE_PATTERN) String code,
                                 @NotBlank @Size(max = 120) String displayName,
                                 @NotNull LocalDate startDate,
                                 @NotNull UUID centerId,
                                 UUID teamId,
                                 @Min(0) @Max(10080) Integer weeklyMinutes,
                                 @Pattern(regexp = "PRESENCIAL|TELETRABAJO|MIXTA") String modality) {
    }

    public record Terminate(@NotNull LocalDate lastWorkingDay,
                            @NotBlank @Size(min = 3, max = 300) String reason) {
    }

    public record Rehire(@NotNull LocalDate startDate, @NotNull UUID centerId, UUID teamId,
                         @Min(0) @Max(10080) Integer weeklyMinutes) {
    }

    public record Transfer(@NotNull UUID centerId, UUID teamId, @NotNull LocalDate effectiveDate,
                           @NotBlank @Size(min = 3, max = 300) String reason) {
    }

    public record ImportError(int row, String field, String code) {
    }

    public record ImportPreview(boolean valid, int rows, List<ImportError> errors,
                                long activeEmployees, int maxActiveEmployees,
                                boolean exceedsQuota) {
    }

    public record ImportResult(int created) {
    }
}
