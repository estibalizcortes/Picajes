# Arquitectura

## Monorepo
```
backend/   Quarkus 3.40.1 · Java 21 · Agroal + JTA + JDBC · Flyway · OpenAPI
frontend/  Angular (PENDIENTE: bloqueado por identidad, ver DECISIONES D-003)
infra/     Compose dev/test/demo/prod-local · secrets locales (ignorados)
scripts/   db-local.sh (Linux) · *.ps1 (Windows)
docs/      esta documentacion
tests/     e2e/ y load/ (PENDIENTE)
```

## Modulos del monolito
`identity` · `tenancy` · `licensing` · `workforce` · `attendance` · `corrections` ·
`scheduling` · `leave` · `reporting` · `notifications` · `audit` · `support` · `platform`.
Implementados en esta fase: `tenancy`, `authz` (transversal) y `attendance` (comando de
fichaje). El resto tiene esquema de datos pero no logica.

## Capa de persistencia: JDBC explicito, no ORM
Decision consciente (ver D-006 y D-008): el modelo usa PK compuestas `(tenant_id, id)` y
el comando de fichaje necesita control exacto de `SELECT ... FOR UPDATE` y del orden de
sentencias dentro de la transaccion. Un ORM con claves compuestas añade complejidad sin
aportar nada aqui. `TenantTx` encapsula la unidad de trabajo; no hay SQL concatenado:
todas las consultas son preparadas con parametros.

## Aislamiento multiempresa (el invariante central)
```
peticion ──> TenantTx.inTenant(tenantId)
                 │
                 ├─ BEGIN
                 ├─ select set_config('app.current_tenant', <uuid>, true)   ← local a la tx
                 ├─ ... trabajo ...
                 └─ COMMIT  (el valor se descarta: el pool no lo arrastra)
```
Cada una de las 41 tablas con `tenant_id` tiene:
- `ENABLE ROW LEVEL SECURITY` + `FORCE ROW LEVEL SECURITY` (afecta tambien al propietario);
- politica `tenant_isolation` con `USING` y `WITH CHECK` sobre `app.current_tenant()`;
- `PRIMARY KEY (tenant_id, id)` y FK compuestas `(tenant_id, x_id)`.

Sin `app.current_tenant` la funcion devuelve `NULL`, la comparacion no es verdadera y no
se devuelve ni se acepta ninguna fila. Con formato invalido, la conversion falla y la
consulta aborta. Ambos casos estan probados (`RowLevelSecurityTest`).

## Entidades y relaciones principales
```
identity ──< membership >── tenant                 (una persona, varias empresas)
membership ──? employee                            (cuenta y identidad laboral son distintas)
employee ──< employment_period                     (alta/baja/recontratacion; sin solapes)
employee ──< contract_schedule_version             (condiciones versionadas por fecha)
employee ──< center_assignment >── center          (pertenencia historica con intervalos)
employee ──< team_assignment  >── team >── center
employee ──1 employee_attendance_state             (estado vivo, fila bloqueable)
employee ──< punch_event                           (APPEND-ONLY, verdad legal)
punch_event ──< correction_request ──1 correction_decision ──< correction_effect
employee ──< work_session_projection               (cache derivada, reconstruible)
employee ──< attendance_incident                   (alerta, nunca sancion)
employee ──< shift_assignment >── shift_template >── center
employee ──< leave_request >── leave_type ──< leave_policy_version
employee ──< leave_balance_entry                   (libro mayor; nunca saldo editado a mano)
tenant   ──1 subscription >── plan_version >── plan
tenant   ──< outbox, notification, report_job, audit_event, retention_hold
```
Globales sin `tenant_id` (y por tanto sin RLS, en repositorios separados):
`identity`, `tenant`, `plan`, `plan_version`, `subscription`, `billing_entry`,
`platform_role`, `platform_audit`, `support_grant`, `commercial_lead`.

## Inmutabilidad del registro legal
`punch_event`, `punch_attempt`, `correction_decision`, `correction_effect`, `audit_event`,
`leave_balance_entry` y `platform_audit` conceden al rol `jornada_app` solo `INSERT` y
`SELECT`. Un `UPDATE` o `DELETE` falla en el motor aunque el codigo tenga un defecto
(probado en `RowLevelSecurityTest.eventoOriginalEsAppendOnly`). Las migraciones y la
retencion usan el rol propietario y nunca se invocan desde un endpoint de usuario.
Esto **no** es inmutabilidad absoluta: quien controla la infraestructura y el rol
propietario puede alterar datos. Ver `SEGURIDAD.md`.

## Tiempo
`TIMESTAMPTZ` en UTC; zona IANA por centro, guardada **en cada evento** (`center_tz`) para
poder reproducir el calculo historico aunque el centro cambie de zona. Fechas laborales en
`date`. Duraciones en segundos enteros. Dinero en centimos (`bigint`). Saldos de vacaciones
en `numeric`, nunca `float`. `Clock` inyectable: las pruebas fijan la hora.

## Identidad (bloqueada)
Diseño: BFF del mismo origen, Quarkus inicia OIDC Authorization Code + PKCE, el navegador
solo recibe cookie de sesion HttpOnly. No hay tokens en `localStorage`, URL ni consola.
Estado real: **sin proveedor OIDC**, y la especificacion prohibe sustituirlo por un login
propio. `IdentityConfigurationGuard` impide arrancar los perfiles `demo` y `prod-local` sin
`quarkus.oidc.auth-server-url`; en `dev` los endpoints autenticados responden 503
`IDENTIDAD_NO_CONFIGURADA`. Ver D-003.
