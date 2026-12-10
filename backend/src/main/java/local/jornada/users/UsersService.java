package local.jornada.users;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.RoleCode;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.ScopeType;
import local.jornada.authz.SqlFragment;
import local.jornada.authz.Target;
import local.jornada.common.Access;
import local.jornada.common.ApiException;
import local.jornada.common.AuditService;
import local.jornada.common.Page;
import local.jornada.common.Sql;
import local.jornada.licensing.Feature;
import local.jornada.licensing.LicenseService;
import local.jornada.tenancy.TenantTx;
import local.jornada.users.UsersDtos.*;
import local.jornada.workforce.EmployeeTargets;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Cuentas, roles y credenciales. El proveedor de identidad guarda las contrasenas;
 * aqui solo se decide QUIEN puede conceder QUE a QUIEN, se vincula la identidad a la
 * empresa y se audita. RRHH conoce solo la contrasena TEMPORAL, nunca la definitiva.
 */
@ApplicationScoped
public class UsersService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String HEX = "0123456789abcdef";

    @Inject
    TenantTx tx;

    @Inject
    Access access;

    @Inject
    IdentityProviderAdmin idp;

    @Inject
    LicenseService licenses;

    @Inject
    AuditService audit;

    @Inject
    Clock clock;

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ================================================== cuenta de un trabajador

    public AccountCreated createWorkerAccount(AuthContext ctx, UUID employeeId, String email) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Target target = EmployeeTargets.load(c, employeeId, today()).orElseThrow(ApiException::notFound);
            access.require(ctx, Permission.ROLE_GRANT, target);
            String[] emp = Sql.one(c, "select display_name, status from employee where id = ?",
                    rs -> new String[]{rs.getString(1), rs.getString(2)}, employeeId)
                    .orElseThrow(ApiException::notFound);
            if (!"ACTIVO".equals(emp[1])) {
                throw new ApiException(409, "EMPLEADO_DE_BAJA", "no se crean cuentas para empleados de baja");
            }
            if (Sql.count(c, "select count(*) from membership where employee_id = ? and status = 'ACTIVA'",
                    employeeId) > 0) {
                throw new ApiException(409, "CUENTA_EXISTE", "el empleado ya tiene una cuenta de acceso");
            }
            assertEmailFree(c, email);
            String username = freshUsername(c, emp[0]);
            String temp = TemporaryPassword.generate();
            UUID identityId = UUID.randomUUID();
            UUID membershipId = UUID.randomUUID();
            Sql.update(c, "insert into identity (id, username, email) values (?, ?, ?)", identityId, username,
                    blankToNull(email));
            Sql.update(c, "insert into membership (tenant_id, id, identity_id, employee_id) values (?, ?, ?, ?)",
                    ctx.tenantId(), membershipId, identityId, employeeId);
            Sql.update(c, "insert into role_assignment (tenant_id, id, membership_id, role_code, scope_type,"
                            + " valid_from, granted_by) values (?, ?, ?, 'TRABAJADOR', 'P', ?, ?)",
                    ctx.tenantId(), UUID.randomUUID(), membershipId, today(), ctx.identityId());
            // El proveedor se llama DENTRO de la transaccion: si falla, no queda cuenta a medias.
            idp.createUser(username, emp[0], email, temp, false);
            audit.log(c, ctx, "account.create", "membership", membershipId, null,
                    Map.of("username", username, "employeeId", employeeId, "role", "TRABAJADOR"), null);
            return new AccountCreated(membershipId, username, temp);
        });
    }

    // ============================================== invitar a un no trabajador

    public AccountCreated inviteUser(AuthContext ctx, InviteUser in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            authorizeGrant(c, ctx, in.role(), in.employeeId());
            RoleRules.validate(in.role(), in.scopeType(), in.scopeId(), in.validFrom(), in.validToExcl());
            if (in.role() == RoleCode.TRABAJADOR && in.employeeId() == null) {
                throw ApiException.badRequest("EMPLEADO_OBLIGATORIO", "un trabajador debe vincularse a un empleado");
            }
            if (in.employeeId() != null && Sql.count(c, "select count(*) from employee where id = ?", in.employeeId()) == 0) {
                throw ApiException.notFound();
            }
            validateScopeTarget(c, in.scopeType(), in.scopeId());
            assertEmailFree(c, in.email());
            String username = freshUsername(c, in.displayName());
            String temp = TemporaryPassword.generate();
            UUID identityId = UUID.randomUUID();
            UUID membershipId = UUID.randomUUID();
            Sql.update(c, "insert into identity (id, username, email) values (?, ?, ?)", identityId, username,
                    blankToNull(in.email()));
            Sql.update(c, "insert into membership (tenant_id, id, identity_id, employee_id) values (?, ?, ?, ?)",
                    ctx.tenantId(), membershipId, identityId, in.employeeId());
            insertRole(c, ctx, membershipId, in.role(), in.scopeType(), in.scopeId(), in.validFrom(), in.validToExcl());
            idp.createUser(username, in.displayName(), in.email(), temp, RoleRules.requiresMfa(in.role()));
            audit.log(c, ctx, "account.invite", "membership", membershipId, null,
                    Map.of("username", username, "role", in.role(), "scope", in.scopeType()), null);
            return new AccountCreated(membershipId, username, temp);
        });
    }

    // ================================================================== roles

    public RoleView grantRole(AuthContext ctx, UUID membershipId, RoleGrant in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            UUID employeeId = Sql.one(c, "select employee_id from membership where id = ? and status = 'ACTIVA'",
                    rs -> rs.getObject(1, UUID.class), membershipId).orElseThrow(ApiException::notFound);
            authorizeGrant(c, ctx, in.role(), employeeId);
            RoleRules.validate(in.role(), in.scopeType(), in.scopeId(), in.validFrom(), in.validToExcl());
            if (in.role() == RoleCode.TRABAJADOR && employeeId == null) {
                throw ApiException.badRequest("EMPLEADO_OBLIGATORIO", "un trabajador debe vincularse a un empleado");
            }
            validateScopeTarget(c, in.scopeType(), in.scopeId());
            UUID id = insertRole(c, ctx, membershipId, in.role(), in.scopeType(), in.scopeId(), in.validFrom(), in.validToExcl());
            audit.log(c, ctx, "role.grant", "role_assignment", id, null,
                    Map.of("membershipId", membershipId, "role", in.role(), "scope", in.scopeType()), null);
            return new RoleView(id, in.role().name(), in.scopeType().name(), in.scopeId(),
                    in.validFrom() == null ? today() : in.validFrom(), in.validToExcl());
        });
    }

    public void revokeRole(AuthContext ctx, UUID roleAssignmentId) {
        tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Object[] row = Sql.one(c, "select ra.role_code, ra.membership_id, m.employee_id from role_assignment ra"
                            + " join membership m on m.id = ra.membership_id"
                            + " where ra.id = ? and ra.revoked_at is null",
                    rs -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)},
                    roleAssignmentId).orElseThrow(ApiException::notFound);
            RoleCode role = RoleCode.valueOf((String) row[0]);
            authorizeGrant(c, ctx, role, (UUID) row[2]);
            if (role == RoleCode.EMPRESA_ADMIN && activeAdmins(c) <= 1) {
                throw new ApiException(409, "ULTIMO_ADMIN", "no se puede quitar al ultimo administrador de la empresa");
            }
            Sql.update(c, "update role_assignment set revoked_at = now() where id = ?", roleAssignmentId);
            audit.log(c, ctx, "role.revoke", "role_assignment", roleAssignmentId,
                    Map.of("role", role), null, null);
            return null;
        });
    }

    /** Revoca la membresia entera y cierra sus sesiones: el acceso cae en la siguiente peticion. */
    public void revokeMembership(AuthContext ctx, UUID membershipId) {
        tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Object[] m = Sql.one(c, "select identity_id, employee_id from membership where id = ? and status = 'ACTIVA'",
                    rs -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, membershipId)
                    .orElseThrow(ApiException::notFound);
            UUID identityId = (UUID) m[0];
            access.require(ctx, Permission.ROLE_GRANT);
            if (identityId.equals(ctx.identityId())) {
                throw new ApiException(409, "AUTORREVOCACION", "no puedes revocar tu propio acceso");
            }
            boolean wasAdmin = Sql.count(c, "select count(*) from role_assignment where membership_id = ?"
                    + " and role_code = 'EMPRESA_ADMIN' and revoked_at is null", membershipId) > 0;
            if (wasAdmin && activeAdmins(c) <= 1) {
                throw new ApiException(409, "ULTIMO_ADMIN", "no se puede revocar al ultimo administrador");
            }
            if (m[1] != null) {
                access.require(ctx, Permission.ROLE_GRANT, EmployeeTargets.load(c, (UUID) m[1], today())
                        .orElseThrow(ApiException::notFound));
            }
            Sql.update(c, "update membership set status = 'REVOCADA', revoked_at = now() where id = ?", membershipId);
            Sql.update(c, "update role_assignment set revoked_at = now() where membership_id = ? and revoked_at is null",
                    membershipId);
            Sql.update(c, "delete from app_session where subject = (select oidc_subject from identity where id = ?)",
                    identityId);
            audit.log(c, ctx, "membership.revoke", "membership", membershipId, null, null, null);
            return null;
        });
    }

    // ======================================================== credenciales

    /** Reinicio individual asistido: contrasena temporal y cambio obligado (spec §2). */
    public CredentialReset resetCredentials(AuthContext ctx, UUID membershipId) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Object[] m = Sql.one(c, "select m.identity_id, m.employee_id, i.username, i.oidc_subject"
                            + " from membership m join identity i on i.id = m.identity_id"
                            + " where m.id = ? and m.status = 'ACTIVA'",
                    rs -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getString(3), rs.getString(4)}, membershipId).orElseThrow(ApiException::notFound);
            if (((UUID) m[0]).equals(ctx.identityId())) {
                throw new ApiException(409, "AUTORRESET", "tu propia contrasena se cambia desde tu perfil");
            }
            if (m[1] != null) {
                access.require(ctx, Permission.ROLE_GRANT, EmployeeTargets.load(c, (UUID) m[1], today())
                        .orElseThrow(ApiException::notFound));
            } else {
                access.require(ctx, Permission.ROLE_GRANT);
                requireTenantWide(ctx);
            }
            String temp = TemporaryPassword.generate();
            idp.resetPassword((String) m[2], temp);
            idp.logoutUser((String) m[2]);
            if (m[3] != null) {
                Sql.update(c, "delete from app_session where subject = ?", m[3]);
            }
            audit.log(c, ctx, "credentials.reset", "membership", membershipId, null, null, null);
            return new CredentialReset(temp);
        });
    }

    // ================================================================ listado

    public Page<UserView> list(AuthContext ctx, String q, Integer page, Integer size) {
        access.require(ctx, Permission.ROLE_GRANT);
        ScopeSet scope = access.scopes(ctx, Permission.ROLE_GRANT);
        int pg = Page.clampPage(page);
        int sz = Page.clampSize(size);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            List<Object> params = new ArrayList<>();
            StringBuilder where = new StringBuilder(" where m.status = 'ACTIVA'");
            if (!scope.tenantWide()) {
                // RRHH solo ve las cuentas de empleados de su ambito; nunca las no vinculadas.
                SqlFragment f = scope.employees("m.employee_id", today());
                where.append(" and m.employee_id is not null and ").append(f.sql());
                params.addAll(f.params());
            }
            if (q != null && !q.isBlank()) {
                where.append(" and (i.username ilike ? or e.display_name ilike ?)");
                String like = "%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                params.add(like);
                params.add(like);
            }
            String from = " from membership m join identity i on i.id = m.identity_id"
                    + " left join employee e on e.id = m.employee_id";
            long total = Sql.count(c, "select count(*)" + from + where, params.toArray());
            List<Object> pp = new ArrayList<>(params);
            pp.add(sz);
            pp.add((long) pg * sz);
            Map<UUID, UserView> users = new LinkedHashMap<>();
            Sql.query(c, "select m.id, i.username, m.employee_id, e.display_name, m.status" + from + where
                    + " order by i.username limit ? offset ?", rs -> {
                UUID id = rs.getObject(1, UUID.class);
                users.put(id, new UserView(id, rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                        rs.getString(5), new ArrayList<>()));
                return null;
            }, pp.toArray());
            if (!users.isEmpty()) {
                Sql.query(c, "select id, membership_id, role_code, scope_type, scope_id, valid_from, valid_to_excl"
                                + " from role_assignment where membership_id = any (?) and revoked_at is null"
                                + " order by role_code",
                        rs -> {
                            users.get(rs.getObject(2, UUID.class)).roles().add(new RoleView(
                                    rs.getObject(1, UUID.class), rs.getString(3), rs.getString(4),
                                    rs.getObject(5, UUID.class), rs.getObject(6, LocalDate.class),
                                    rs.getObject(7, LocalDate.class)));
                            return null;
                        }, users.keySet());
            }
            return new Page<>(new ArrayList<>(users.values()), pg, sz, total);
        });
    }

    // =========================================================== reglas internas

    /**
     * Quien concede lo que no posee no puede (spec §5): RRHH solo concede TRABAJADOR dentro
     * de su ambito; el resto de roles lo concede unicamente quien tiene el permiso en
     * toda la empresa. Los roles personalizados exigen el plan que los incluye.
     */
    private void authorizeGrant(Connection c, AuthContext ctx, RoleCode role, UUID employeeId) throws SQLException {
        access.require(ctx, Permission.ROLE_GRANT);
        if (role != RoleCode.TRABAJADOR) {
            requireTenantWide(ctx);
        } else if (employeeId != null) {
            access.require(ctx, Permission.ROLE_GRANT, EmployeeTargets.load(c, employeeId, today())
                    .orElseThrow(ApiException::notFound));
        }
        if (role == RoleCode.PERSONALIZADO) {
            licenses.assertFeatureWritable(c, ctx.tenantId(), today(), Feature.ROLES_PERSONALIZADOS);
        }
    }

    private void requireTenantWide(AuthContext ctx) {
        if (!access.scopes(ctx, Permission.ROLE_GRANT).tenantWide()) {
            throw new ApiException(403, "SIN_PERMISO", "solo la administracion de la empresa puede conceder este rol");
        }
    }

    private void validateScopeTarget(Connection c, ScopeType scope, UUID scopeId) throws SQLException {
        if (scope == ScopeType.C || scope == ScopeType.A) {
            if (Sql.count(c, "select count(*) from center where id = ?", scopeId) == 0) {
                throw ApiException.badRequest("CENTRO_INVALIDO", "el centro no existe");
            }
        } else if (scope == ScopeType.E) {
            if (Sql.count(c, "select count(*) from team where id = ?", scopeId) == 0) {
                throw ApiException.badRequest("EQUIPO_INVALIDO", "el equipo no existe");
            }
        }
    }

    private UUID insertRole(Connection c, AuthContext ctx, UUID membershipId, RoleCode role, ScopeType scope,
                            UUID scopeId, LocalDate from, LocalDate toExcl) throws SQLException {
        UUID id = UUID.randomUUID();
        Sql.update(c, "insert into role_assignment (tenant_id, id, membership_id, role_code, scope_type, scope_id,"
                        + " valid_from, valid_to_excl, granted_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                ctx.tenantId(), id, membershipId, role.name(), scope.name(), scopeId,
                from == null ? today() : from, toExcl, ctx.identityId());
        return id;
    }

    private long activeAdmins(Connection c) throws SQLException {
        return Sql.count(c, "select count(distinct m.id) from role_assignment ra"
                + " join membership m on m.id = ra.membership_id and m.status = 'ACTIVA'"
                + " where ra.role_code = 'EMPRESA_ADMIN' and ra.revoked_at is null");
    }

    /** Usuario global unico: inicial + apellido + 4 hex, p. ej. {@code alopez.3fa9}. */
    private String freshUsername(Connection c, String displayName) throws SQLException {
        String ascii = Normalizer.normalize(displayName.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", "");
        String[] w = ascii.trim().split("\\s+");
        String base = w.length > 1 ? w[0].charAt(0) + w[w.length - 1] : (w[0].isEmpty() ? "usuario" : w[0]);
        base = base.length() > 20 ? base.substring(0, 20) : base;
        for (int i = 0; i < 20; i++) {
            StringBuilder suffix = new StringBuilder();
            for (int k = 0; k < 4; k++) {
                suffix.append(HEX.charAt(RANDOM.nextInt(HEX.length())));
            }
            String candidate = base + "." + suffix;
            if (Sql.count(c, "select count(*) from identity where username = ?", candidate) == 0
                    && idp.findSubject(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new ApiException(500, "USERNAME_NO_GENERADO", "no se pudo generar un nombre de acceso unico");
    }

    /**
     * El correo identifica a UNA persona en toda la plataforma. Si ya esta en uso se
     * rechaza sin decir de quien es (no se convierte en un oraculo de usuarios); vincular
     * a una persona que ya tiene cuenta en otra empresa es un tramite de plataforma.
     */
    private void assertEmailFree(Connection c, String email) throws SQLException {
        if (email != null && !email.isBlank()
                && Sql.count(c, "select count(*) from identity where lower(email) = lower(?)", email.trim()) > 0) {
            throw new ApiException(409, "EMAIL_NO_DISPONIBLE", "ese correo no se puede usar para una cuenta nueva");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @SuppressWarnings("unused")
    private Optional<Void> unused() {
        return Optional.empty();
    }
}
