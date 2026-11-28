# Estado del proyecto

**Fecha:** 2026-11-28 · **Fase actual:** 2 (parcial) con el nucleo de la fase 4 adelantado
**Veredicto global:** PARCIAL. Base de datos, aislamiento, autorizacion y comando de
fichaje implementados y probados. Identidad BLOQUEADA. Sin interfaz de usuario.

## Por fase
| Fase | Estado | Detalle |
|---|---|---|
| 1 · auditoria, memoria, ER, RBAC, decisiones | **TERMINADO** | entorno auditado, `CLAUDE.md`, ER en `ARQUITECTURA.md`, matriz en `PERMISOS.md`, 9 decisiones registradas |
| 2 · esqueleto, migraciones, RLS, scripts | **PARCIAL** | 6 migraciones, 47 tablas, RLS+FORCE+politica en las 41 con `tenant_id`, `TenantTx`, `scripts/db-local.sh` funcionando. Falta: identidad (BLOQUEADO), UI base, Compose verificado |
| 3 · plataforma, licencias, personal | **PENDIENTE** | esquema creado, sin logica ni endpoints |
| 4 · fichaje, quiosco, correcciones, informes | **PARCIAL** | comando de fichaje completo y probado; calculo de jornada completo y probado. Falta quiosco, correcciones, incidencias, informes |
| 5 · turnos, vacaciones, bolsa, notificaciones | **PENDIENTE** | esquema creado (con exclusiones de solape en el motor), sin logica |
| 6 · soporte, landing, offline, accesibilidad | **PENDIENTE** | esquema de soporte y leads creado |
| 7 · dataset, E2E, carga, auditoria defensiva | **PENDIENTE** | |
| 8 · documentacion final, demo, checklist | **PARCIAL** | documentacion tecnica escrita; manuales de usuario pendientes |

## Bloqueo que decide el siguiente paso
**Identidad.** La especificacion exige OIDC y prohibe el fallback a un login propio. Este
entorno no tiene daemon Docker, asi que no hay Keycloak. Consecuencias en cadena: sin
sesion no hay interfaz de usuario con sentido, ni quiosco, ni pruebas E2E, ni auditoria de
accesibilidad. **Requiere una decision humana**: aprobar un proveedor OIDC (Keycloak u otro
de los evaluados en D-003) e instalarlo, o autorizar explicitamente otra via.

## Ultima ejecucion de pruebas
`cd backend && ./mvnw -B test` → **417 pruebas, 0 fallos, 0 errores. BUILD SUCCESS.**
Detalle y escenarios de aceptacion cubiertos en `EVIDENCIAS.md`.

## Archivos relevantes
```
backend/src/main/resources/db/migration/V1..V6              esquema, RLS, privilegios
backend/src/main/java/local/jornada/tenancy/TenantTx.java    aislamiento por transaccion
backend/src/main/java/local/jornada/authz/                   catalogo, matriz, decision
backend/src/main/java/local/jornada/attendance/              estados, calculo, comando
backend/src/test/java/local/jornada/                         417 pruebas
scripts/db-local.sh                                          ciclo de vida de la BD
docs/                                                        esta documentacion
```

## Git
Rama `claude/new-session-jlaack`, **confirmada y publicada** en `origin`:
commit `c480f12` (79 archivos, 6.397 lineas), arbol limpio y local al dia con el remoto.
El trabajo ya no se pierde si se descarta el entorno.

Autorizados desde el 2026-11-28: commit y push a esta rama, abrir pull request hacia
`main` y fusionarlo. `main` se modifica siempre via pull request, nunca con push directo,
y un merge exige suite en verde con las pruebas registradas en `EVIDENCIAS.md`.

Siguen requiriendo autorizacion expresa y caso por caso: despliegue, publicacion,
exposicion a Internet y cualquier reescritura de historia. Fusionar a `main` no convierte
el producto en apto para clientes reales: eso lo determina `PRODUCCION.md`.

## Proximo comando reproducible
```bash
# 1. Levantar la base de datos local y aplicar el esquema
cd /home/user/Picajes
scripts/db-local.sh start
scripts/db-local.sh provision
scripts/db-local.sh create jornada_dev
scripts/db-local.sh migrate jornada_dev

# 2. Ejecutar la suite completa (necesita jornada_test y jornada_demo creadas igual)
cd backend && ./mvnw -B test
```

## Siguiente trabajo, en orden
1. **Desbloquear identidad** (decision humana). Hasta entonces, no tiene sentido construir
   interfaz.
2. Modulo `licensing`: cupos con bloqueo transaccional y transiciones TRIAL→ACTIVE→GRACE→
   RESTRICTED→CANCELLED, con `Clock` inyectable (escenarios LIC-01 a LIC-07).
3. Modulo `workforce`: altas, bajas, recontratacion, importacion CSV atomica
   (EMP-01 a EMP-04).
4. Modulo `corrections`: solicitud, decision con doble revisor, reconstruccion de la
   secuencia efectiva (COR-01 a COR-06).
5. Job de incidencias con deduplicacion (ATT-09) y procesador de outbox idempotente
   (OPS-02).
6. Informes legales con sanitizacion de formulas en CSV/XLSX (REP-01 a REP-05).
