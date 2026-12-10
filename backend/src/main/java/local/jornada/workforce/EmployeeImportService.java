package local.jornada.workforce;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.Target;
import local.jornada.common.Access;
import local.jornada.common.ApiException;
import local.jornada.common.AuditService;
import local.jornada.common.Sql;
import local.jornada.licensing.LicenseService;
import local.jornada.tenancy.TenantTx;
import local.jornada.workforce.WorkforceDtos.*;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Importacion CSV de personal (spec §6.3). Atomica: o se crea todo el lote o nada.
 * No se guarda si hay una fila invalida ni si el lote supera el cupo. Los errores se
 * devuelven por fila y campo con un codigo, NUNCA con el valor ni volcado a logs.
 */
@ApplicationScoped
public class EmployeeImportService {

    public static final int MAX_CHARS = 1_000_000;
    public static final int MAX_ROWS = 2000;
    private static final int MAX_ERRORS = 200;
    private static final Pattern CODE = Pattern.compile(WorkforceDtos.CODE_PATTERN);
    // STRICT: en modo SMART (por defecto) "31/02/2026" se convertia en silencio en 28/02.
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    @Inject
    TenantTx tx;

    @Inject
    Access access;

    @Inject
    WorkforceService workforce;

    @Inject
    LicenseService licenses;

    @Inject
    AuditService audit;

    @Inject
    Clock clock;

    private record Analysis(List<EmployeeCreate> rows, List<ImportError> errors, int rowCount) {
    }

    public ImportPreview preview(AuthContext ctx, String csv) {
        access.require(ctx, Permission.EMPLOYEE_IMPORT);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Analysis a = analyze(c, ctx, csv);
            long active = licenses.activeEmployees(c);
            int max = licenses.entitlements(c, ctx.tenantId(), LocalDate.now(clock))
                    .map(e -> e.maxActiveEmployees()).orElse(0);
            boolean exceeds = active + a.rows().size() > max;
            return new ImportPreview(a.errors().isEmpty() && !exceeds, a.rowCount(), a.errors(),
                    active, max, exceeds);
        });
    }

    public ImportResult confirm(AuthContext ctx, String csv) {
        access.require(ctx, Permission.EMPLOYEE_IMPORT);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Analysis a = analyze(c, ctx, csv);
            if (!a.errors().isEmpty()) {
                throw new ApiException(422, "IMPORTACION_INVALIDA",
                        "el fichero tiene " + a.errors().size() + " errores: no se ha guardado nada");
            }
            if (a.rows().isEmpty()) {
                throw new ApiException(422, "IMPORTACION_VACIA", "el fichero no contiene filas");
            }
            // Bloquea el tenant y comprueba TODO el lote de una vez: una carrera con otra
            // alta no puede dejar pasar un lote que no cabe (LIC-02).
            licenses.assertCanAddEmployees(c, ctx.tenantId(), LocalDate.now(clock), a.rows().size());
            for (EmployeeCreate row : a.rows()) {
                workforce.hire(c, ctx, row);
            }
            audit.log(c, ctx, "employee.import", "employee", null, null, Map.of("created", a.rows().size()), null);
            return new ImportResult(a.rows().size());
        });
    }

    // ------------------------------------------------------------------ analisis

    private Analysis analyze(Connection c, AuthContext ctx, String csvRaw) throws SQLException {
        if (csvRaw == null || csvRaw.isBlank()) {
            throw ApiException.badRequest("CSV_VACIO", "el fichero esta vacio");
        }
        if (csvRaw.length() > MAX_CHARS) {
            throw new ApiException(413, "CSV_DEMASIADO_GRANDE", "el fichero supera el tamano maximo");
        }
        String csv = csvRaw.startsWith("﻿") ? csvRaw.substring(1) : csvRaw;
        List<List<String>> table = Csv.parse(csv, Csv.detectDelimiter(csv));
        if (table.size() < 2) {
            throw ApiException.badRequest("CSV_SIN_FILAS", "el fichero necesita cabecera y al menos una fila");
        }
        if (table.size() - 1 > MAX_ROWS) {
            throw new ApiException(413, "CSV_DEMASIADAS_FILAS", "maximo " + MAX_ROWS + " filas por importacion");
        }
        Map<String, Integer> col = headers(table.get(0));
        for (String required : List.of("codigo", "nombre", "fecha_alta", "centro")) {
            if (!col.containsKey(required)) {
                throw ApiException.badRequest("CSV_CABECERA", "falta la columna obligatoria '" + required + "'");
            }
        }

        Map<String, UUID[]> centers = new HashMap<>();   // codigo -> {id, activo?}
        Map<String, Boolean> centerActive = new HashMap<>();
        Sql.query(c, "select id, code, status from center", rs -> {
            centers.put(rs.getString(2), new UUID[]{rs.getObject(1, UUID.class)});
            centerActive.put(rs.getString(2), "ACTIVO".equals(rs.getString(3)));
            return null;
        });
        Map<String, UUID> teams = new HashMap<>();       // "centerId|nombre" -> id
        Sql.query(c, "select id, center_id, name from team where status = 'ACTIVO'", rs -> {
            teams.put(rs.getObject(2, UUID.class) + "|" + rs.getString(3).toLowerCase(Locale.ROOT),
                    rs.getObject(1, UUID.class));
            return null;
        });
        Set<String> existing = new HashSet<>(Sql.query(c, "select employee_code from employee",
                rs -> rs.getString(1)));

        List<EmployeeCreate> rows = new ArrayList<>();
        List<ImportError> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (int i = 1; i < table.size(); i++) {
            List<String> r = table.get(i);
            int line = i + 1;   // numero de fila tal como la ve la persona en la hoja de calculo
            int before = errors.size();
            String code = cell(r, col, "codigo");
            String name = cell(r, col, "nombre");
            String dateRaw = cell(r, col, "fecha_alta");
            String centerCode = cell(r, col, "centro");
            String teamName = cell(r, col, "equipo");
            String hours = cell(r, col, "horas_semana");

            if (!CODE.matcher(code).matches()) {
                error(errors, line, "codigo", "CODIGO_INVALIDO");
            } else if (!seen.add(code.toLowerCase(Locale.ROOT))) {
                error(errors, line, "codigo", "CODIGO_REPETIDO_EN_FICHERO");
            } else if (existing.contains(code)) {
                error(errors, line, "codigo", "CODIGO_EXISTE");
            }
            if (name.isBlank() || name.length() > 120) {
                error(errors, line, "nombre", "NOMBRE_INVALIDO");
            }
            LocalDate date = parseDate(dateRaw);
            if (date == null || date.isAfter(LocalDate.now(clock).plusYears(1))) {
                error(errors, line, "fecha_alta", "FECHA_INVALIDA");
            }
            UUID centerId = null;
            if (!centers.containsKey(centerCode)) {
                error(errors, line, "centro", "CENTRO_DESCONOCIDO");
            } else if (!centerActive.get(centerCode)) {
                error(errors, line, "centro", "CENTRO_ARCHIVADO");
            } else {
                centerId = centers.get(centerCode)[0];
                LocalDate when = date == null ? LocalDate.now(clock) : date;
                if (!access.allowed(ctx, Permission.EMPLOYEE_IMPORT,
                        new Target(null, Set.of(centerId), Set.of(), when))) {
                    error(errors, line, "centro", "CENTRO_FUERA_DE_AMBITO");
                    centerId = null;
                }
            }
            UUID teamId = null;
            if (!teamName.isBlank() && centerId != null) {
                teamId = teams.get(centerId + "|" + teamName.toLowerCase(Locale.ROOT));
                if (teamId == null) {
                    error(errors, line, "equipo", "EQUIPO_DESCONOCIDO");
                }
            }
            Integer minutes = null;
            if (!hours.isBlank()) {
                minutes = parseMinutes(hours);
                if (minutes == null) {
                    error(errors, line, "horas_semana", "HORAS_INVALIDAS");
                }
            }
            String modality = cell(r, col, "modalidad").toUpperCase(Locale.ROOT);
            if (!modality.isBlank() && !Set.of("PRESENCIAL", "TELETRABAJO", "MIXTA").contains(modality)) {
                error(errors, line, "modalidad", "MODALIDAD_INVALIDA");
            }
            if (errors.size() == before && date != null && centerId != null) {
                rows.add(new EmployeeCreate(code, name.trim(), date, centerId, teamId, minutes,
                        modality.isBlank() ? null : modality));
            }
        }
        return new Analysis(rows, errors, table.size() - 1);
    }

    private static void error(List<ImportError> errors, int row, String field, String code) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(new ImportError(row, field, code));
        }
    }

    private static Map<String, Integer> headers(List<String> header) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String h = Normalizer.normalize(header.get(i).trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "").replace(' ', '_');
            map.putIfAbsent(h, i);
        }
        return map;
    }

    private static String cell(List<String> row, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        return i == null || i >= row.size() ? "" : row.get(i).trim();
    }

    private static LocalDate parseDate(String raw) {
        for (DateTimeFormatter f : List.of(DateTimeFormatter.ISO_LOCAL_DATE, DMY)) {
            try {
                return LocalDate.parse(raw, f);
            } catch (DateTimeParseException ignored) {
                // prueba el siguiente formato
            }
        }
        return null;
    }

    /** "37,5" o "37.5" horas -> minutos exactos; sin coma flotante. */
    private static Integer parseMinutes(String raw) {
        try {
            BigDecimal minutes = new BigDecimal(raw.replace(',', '.')).multiply(BigDecimal.valueOf(60));
            if (minutes.stripTrailingZeros().scale() > 0 || minutes.signum() < 0
                    || minutes.compareTo(BigDecimal.valueOf(10080)) > 0) {
                return null;
            }
            return minutes.intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }
}
