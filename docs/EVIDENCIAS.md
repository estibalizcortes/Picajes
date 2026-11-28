# Evidencias de pruebas ejecutadas

Solo se registran pruebas **realmente ejecutadas** en este entorno. Lo que no se ha
ejecutado aparece como NO VERIFICADO, no como aprobado.

## Entorno de ejecucion
| Elemento | Valor |
|---|---|
| Fecha | 2026-11-28 |
| Sistema | Linux 6.18 (contenedor de desarrollo en la nube), 4 CPU, 16 GB RAM |
| Java | OpenJDK 21.0.13.1 |
| Maven | 3.9.11 (via Maven Wrapper) |
| PostgreSQL | 16.15 (clúster local `16/main`, loopback 5432) |
| Node / npm | 22.23.5 / 10.9.9 (sin usar todavia) |
| Docker | cliente 29.9.3 presente, **daemon ausente** (`/var/run/docker.sock` no existe) |
| PowerShell | **no instalado** |

## Ejecucion: suite completa del backend
Comando: `cd backend && ./mvnw -B test`

```
Running local.jornada.attendance.AttendanceServiceTest
Tests run: 12,  Failures: 0, Errors: 0, Skipped: 0   (2,163 s)
Running local.jornada.attendance.AttendanceStateMachineTest
Tests run: 15,  Failures: 0, Errors: 0, Skipped: 0   (0,134 s)
Running local.jornada.attendance.WorkTimeCalculatorTest
Tests run: 11,  Failures: 0, Errors: 0, Skipped: 0   (0,052 s)
Running local.jornada.authz.AuthorizationServiceTest
Tests run: 367, Failures: 0, Errors: 0, Skipped: 0   (0,334 s)
Running local.jornada.tenancy.FlywayMigrationTest
Tests run: 1,   Failures: 0, Errors: 0, Skipped: 0   (0,856 s)
Running local.jornada.tenancy.RowLevelSecurityTest
Tests run: 11,  Failures: 0, Errors: 0, Skipped: 0   (0,220 s)

Results:  Tests run: 417, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```
Las pruebas de `tenancy` y `AttendanceServiceTest` corren contra **PostgreSQL real**
(base `jornada_test`), no contra una base en memoria.

## Verificacion del esquema
Comando: consulta de catalogo sobre `jornada_dev` tras `scripts/db-local.sh migrate`.

| Comprobacion | Esperado | Observado |
|---|---|---|
| Tablas en `public` | — | 47 |
| Tablas con `tenant_id` | — | 41 |
| Con `relrowsecurity` | 41 | **41** |
| Con `relforcerowsecurity` | 41 | **41** |
| Politicas `tenant_isolation` | 41 | **41** |
| Privilegios de `jornada_app` sobre `punch_event` | `INSERT, SELECT` | **`INSERT, SELECT`** |

Comando: `FlywayMigrationTest` sobre `jornada_demo` con el esquema borrado previamente.

| Comprobacion | Esperado | Observado |
|---|---|---|
| Migraciones aplicadas desde cero | 6 | **6** |
| Version de esquema alcanzada | `6` | **`6`** |
| Tablas con `tenant_id` sin RLS/FORCE/politica | 0 | **0** |
| Privilegios de `jornada_app` sobre `punch_event` | `INSERT,SELECT` | **`INSERT,SELECT`** |

## Escenarios de la tabla de aceptacion
| ID | Escenario | Resultado | Prueba |
|---|---|---|---|
| TEN-01 | Consulta de un recurso de otra empresa | **PASA** · 404 generico sin fuga | `empleadoDeOtroTenant` |
| TEN-02 | Escritura dirigida a otro tenant | **PASA** · rechazada por `WITH CHECK` | `noSePuedeEscribirEnOtroTenant` |
| TEN-04 | Conexion reutilizada tras error y tras commit | **PASA** · no conserva el tenant | `poolNoArrastraTenant`, `tenantEsLocalALaTransaccion` |
| TEN-05 | FK a un centro de otra empresa | **PASA** · rechazada en la BD | `fkCruzadaRechazada` |
| TEN-07 | Consulta sin tenant / con tenant invalido | **PASA** · cero filas / error controlado | `sinTenantCeroFilas`, `tenantInvalidoNoDaAcceso` |
| TEN-08 | Responsable consulta centro no autorizado | **PASA** | `responsableNoAccedeAOtroCentro`, `pertenenciaHistorica` |
| EMP-02 | Empleado sin periodo vigente | **PASA** · no ficha | `empleoNoVigente` |
| ATT-01 | Entrada valida | **PASA** · TRABAJANDO + sello de servidor + outbox + auditoria | `entradaValida` |
| ATT-02 | Pausa y retorno | **PASA** | `pausaYRetorno` |
| ATT-03 | Salida desde pausa | **PASA** · sin evento ficticio | `salidaDesdePausa` |
| ATT-04 | Entrada doble secuencial | **PASA** · 409 con estado actual | `entradaDobleSecuencial` |
| ATT-05 | Dos claves simultaneas | **PASA** · 1 confirmada, 1 conflicto, 1 evento | `dosClavesSimultaneas` |
| ATT-06 | Misma clave, misma carga | **PASA** · mismo evento, sin duplicar | `idempotenciaMismaCarga` |
| ATT-07 | Misma clave, carga distinta | **PASA** · 409 | `idempotenciaCargaDistinta` |
| ATT-08 | Salida sin entrada | **PASA** · 409 | `salidaSinEntrada` |
| ATT-10 | Turno nocturno con cambio de dia | **PASA** · 8 h, 2 h + 6 h | `turnoNocturnoSinPausa` |
| ATT-11 | DST adelanto y retraso | **PASA** · 7 h y 9 h exactas | `dstAdelanto`, `dstRetraso` |
| ATT-12 | Jornada partida | **PASA** · 2 sesiones, 8 h sin duplicar | `jornadaPartida` |
| ATT-13 | Intento de editar el evento original | **PASA** · `permission denied` del motor | `eventoOriginalEsAppendOnly` |
| ATT-14 | Cambio de centro con jornada abierta | **PASA** · 409; permitido tras cerrar | `cambioDeCentroConJornadaAbierta` |
| KIO-02 | Empleado de otro centro | **PASA** · no ficha | `centroNoPermitido` |
| COR-02 | Autoaprobacion | **PASA** · denegada | `autoaprobacionDenegada` |
| RBAC | Matriz completa rol x permiso, permitido y denegado | **PASA** · 367 casos | `AuthorizationServiceTest` |

## NO VERIFICADO
| Area | Motivo |
|---|---|
| AUTH-01 a AUTH-04 (login, MFA, revocacion, CSRF) | no hay proveedor de identidad (D-003) |
| LIC-01 a LIC-07 (licencias, cupos, trial, grace) | modulo no implementado |
| KIO-01, KIO-03, KIO-04 (PIN, terminal revocado, borrado de pantalla) | quiosco no implementado |
| OFF-01 a OFF-04 (offline) | no implementado |
| COR-01, COR-03 a COR-06 (flujo de correcciones) | logica no implementada |
| SCH-*, LEA-*, REP-*, SUP-*, PRIV-* | modulos no implementados |
| UI-01 a UI-03 | no hay frontend |
| OPS-01 (backup y restauracion) | sin script de backup y sin segundo entorno |
| OPS-02 (reinicio durante outbox) | no hay procesador de outbox |
| Carga (10/50/200 VU) | sin k6 ni JMeter instalados; no se instala nada global sin permiso |
| Perfiles Compose, Keycloak, Mailpit | sin daemon Docker (D-002) |
| Scripts `.ps1` | sin PowerShell en este entorno (D-007) |
| Escaner de CVE, de secretos, analisis estatico, pruebas dinamicas | no ejecutados |
| Accesibilidad WCAG 2.2 AA | no hay interfaz que auditar |

## Cobertura
No se ha medido cobertura: JaCoCo no esta configurado todavia. Las 417 pruebas cubren la
maquina de estados completa (12 de 12 combinaciones), el calculo de jornada con los
ejemplos exactos de la especificacion, las 341 celdas de la matriz RBAC mas 26 casos de
reglas transversales, y el aislamiento multiempresa. **Cobertura no equivale a correccion**
y los modulos no implementados no tienen cobertura alguna.
