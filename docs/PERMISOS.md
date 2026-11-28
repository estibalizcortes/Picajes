# Permisos: catalogo y matriz

La fuente de verdad ejecutable es `backend/src/main/java/local/jornada/authz/`
(`Permission`, `RolePermissionMatrix`, `AuthorizationService`), con 367 pruebas que
recorren **todas** las celdas rol x permiso, permitidas y denegadas.

## Catalogo (codigos estables)
`directory.read` · `employee.manage` · `employee.contract.edit` · `employee.assign` ·
`employee.import` · `center.configure` · `role.grant` · `device.manage` · `pin.reset` ·
`attendance.punch` · `attendance.read` · `correction.request` · `correction.approve` ·
`incident.resolve` · `punch.edit_original` *(reservado: siempre denegado)* ·
`shift.template.manage` · `shift.publish` · `shift.read` · `leave.policy.configure` ·
`leave.request_own` · `leave.approve` · `leave.balance.read` · `leave.balance.adjust` ·
`report.export_legal` · `report.download_own` · `stats.read` ·
`policy.schedule.configure` · `audit.read` · `subscription.read` ·
`subscription.cancel_request` · `support.authorize`

## Ambitos
| Codigo | Significado |
|---|---|
| `P` | propio |
| `E` | equipo asignado |
| `C` | centro asignado |
| `T` | empresa completa |
| `A` | autorizacion documentada con periodo y centros |
| `ASSIGNED` | marcador de la matriz para "T/C" y "C/E": el ambito que **conste asignado**. Sin asignacion, denegado. Nunca se amplia a `T` |

`—` = denegado. El asterisco de la especificacion se implementa como
`requiresDelegation`: exige una fila vigente en `approval_delegation`.

## Matriz (identica a la especificacion §5)
| Accion | Admin | RRHH | Resp. centro | Supervisor | Planif. | Trab. | Asesoria | RLT/Aud. | Direccion |
|---|---|---|---|---|---|---|---|---|---|
| `directory.read` | T | ASSIGNED | C | E | ASSIGNED | P | — | — | — |
| `employee.manage` | T | ASSIGNED | — | — | — | — | — | — | — |
| `employee.contract.edit` | T | ASSIGNED | — | — | — | — | — | — | — |
| `employee.assign` | T | ASSIGNED | C* | — | — | — | — | — | — |
| `employee.import` | T | ASSIGNED | — | — | — | — | — | — | — |
| `center.configure` | T | — | — | — | — | — | — | — | — |
| `role.grant` | T | ASSIGNED (solo TRABAJADOR) | — | — | — | — | — | — | — |
| `device.manage` | T | — | — | — | — | — | — | — | — |
| `pin.reset` | T | ASSIGNED | C* | — | — | P (step-up) | — | — | — |
| `attendance.punch` | P† | P† | P† | P† | P† | P† | — | — | — |
| `attendance.read` | T | ASSIGNED | C | E | — | P | A | A | — |
| `correction.request` | T | ASSIGNED | C | E | — | P | — | — | — |
| `correction.approve` | T‡ | ASSIGNED‡ | C*‡ | E*‡ | — | — | — | — | — |
| `incident.resolve` | T | ASSIGNED | C | E* | — | — | — | — | — |
| `punch.edit_original` | — | — | — | — | — | — | — | — | — |
| `shift.template.manage` | T | ASSIGNED | C* | — | ASSIGNED | — | — | — | — |
| `shift.publish` | T | ASSIGNED | C* | — | ASSIGNED | — | — | — | — |
| `shift.read` | T | ASSIGNED | C | E | ASSIGNED | P | — | — | — |
| `leave.policy.configure` | T | ASSIGNED* | — | — | — | — | — | — | — |
| `leave.request_own` | P† | P† | P† | P† | P† | P† | — | — | — |
| `leave.approve` | T‡ | ASSIGNED‡ | C*‡ | E*‡ | — | — | — | — | — |
| `leave.balance.read` | T | ASSIGNED | C | E | ASSIGNED* | P | — | — | — |
| `leave.balance.adjust` | T | ASSIGNED | — | — | — | — | — | — | — |
| `report.export_legal` | T | ASSIGNED | C* | E* | — | P | A | A | — |
| `report.download_own` | P† | P† | P† | P† | P† | P† | — | — | — |
| `stats.read` | T | ASSIGNED | C | E | ASSIGNED* | P | — | — | ASSIGNED |
| `policy.schedule.configure` | T | ASSIGNED* | — | — | — | — | — | — | — |
| `audit.read` | T | ASSIGNED* | — | — | — | — | — | — | — |
| `subscription.read` | T | — | — | — | — | — | — | — | — |
| `subscription.cancel_request` | T | — | — | — | — | — | — | — | — |
| `support.authorize` | T | — | — | — | — | — | — | — | — |

`*` exige delegacion explicita · `†` exige empleado vinculado y activo ·
`‡` denegado si el decisor es el beneficiario (prohibicion absoluta de autoaprobacion).

## Reglas transversales comprobadas
1. **DENY por defecto.** Lo que no figura en la matriz esta denegado. Los roles de
   plataforma no participan: no obtienen ningun permiso laboral.
2. **Permiso reservado.** `punch.edit_original` se deniega para los 11 roles, incluidos
   los personalizados que lo soliciten (`rolPersonalizadoNoObtieneReservados`).
3. **Sin autoaprobacion.** Aprobar correccion o ausencia propia se deniega aunque el rol
   tenga el permiso y el ambito (`autoaprobacionDenegada`).
4. **El ambito no se amplia.** Un supervisor con ambito de equipo no alcanza a otro
   equipo del mismo centro (`ambitoNoSeAmplia`).
5. **Pertenencia historica.** La comprobacion se hace en la fecha del registro: un
   traslado no concede acceso retroactivo al centro nuevo ni retira el periodo en que la
   persona si pertenecia al anterior (`pertenenciaHistorica`).
6. **Terceros acotados.** Asesoria, RLT y auditor solo leen y exportan dentro del periodo
   y los centros autorizados, y no pueden mutar nada (`asesoriaAcotada`).
7. **Direccion sin drilldown.** Solo `stats.read`; nunca fichajes ni exportacion legal
   (`direccionSoloAgregados`).
8. **Step-up.** El reset del PIN propio exige reautenticacion reforzada
   (`resetPinPropioExigeStepUp`).
