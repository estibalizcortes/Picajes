# Dominio: estados, concurrencia y calculo

## Estados de jornada
```
        ENTRADA                INICIO_PAUSA
FUERA ───────────> TRABAJANDO ──────────────> PAUSA
  ^                  │   ^                      │
  │     SALIDA       │   └──── FIN_PAUSA ───────┘
  └──────────────────┘                          │
  └───────────── SALIDA (cierra la pausa a la hora real) ─┘
```
Las 5 transiciones validas son las unicas: las otras 7 de las 12 combinaciones posibles se
rechazan con **409** devolviendo el estado actual. Verificado exhaustivamente en
`AttendanceStateMachineTest` (15 casos, cobertura de las 12 combinaciones).

Lo que el sistema **no** hace, por diseño:
- no autocierra por medianoche, fin de turno, exceso de horas ni desconexion;
- no inventa un `FIN_PAUSA` cuando se sale desde pausa: cierra la pausa en el instante
  real de la salida;
- no impide fichar la salida por falta de plan, pausa irregular o exceso de horas;
- admite varias entradas y salidas el mismo dia (jornada partida).

## Concurrencia del comando de fichaje
Una sola transaccion por peticion:
```
BEGIN
  set_config('app.current_tenant', tenant, true)
  ¿clave de idempotencia conocida?
      misma carga  -> devuelve la respuesta original, no inserta nada   (ATT-06)
      carga distinta -> 409 IDEMPOTENCIA_DISTINTA                       (ATT-07)
  SELECT ... FOR UPDATE sobre employee_attendance_state   ← serializa por empleado
  valida empleo vigente, centro adscrito y centro activo
  valida la transicion de estado                                        (ATT-04, ATT-08)
  INSERT punch_event   (hora = reloj del servidor, nunca del cliente)
  UPDATE employee_attendance_state (+1 version)
  INSERT outbox (dedup por evento) + INSERT audit_event
  INSERT idempotency_record
COMMIT
```
Dos peticiones simultaneas con claves distintas se serializan en el bloqueo de fila: una
confirma y la otra recibe 409. Verificado con dos hilos reales en
`AttendanceServiceTest.dosClavesSimultaneas`.

## Ejemplos de calculo (todos verificados)
Zona `Europe/Madrid`. La duracion es siempre la diferencia entre instantes UTC: nunca se
restan horas locales ni se redondea en el calculo.

| Caso | Entrada → salida | Resultado | Reparto por dia local |
|---|---|---|---|
| Nocturno | 10/02 22:00 → 11/02 06:00 | **8 h** | 2 h el dia 10 · 6 h el dia 11 |
| Nocturno con pausa no remunerada 01:00–01:30 | igual | **7 h 30** | 2 h · 5 h 30 |
| Pausa remunerada 10:00–10:20 | 08:00 → 16:00 | **8 h** | 8 h |
| DST adelanto (noche del 28→29 de marzo de 2026) | 22:00 → 06:00 | **7 h** | — |
| DST retraso (noche del 24→25 de octubre de 2026) | 22:00 → 06:00 | **9 h** | — |
| Jornada partida | 09:00–13:00 y 16:00–20:00 | **8 h** en 2 sesiones | 8 h el mismo dia |
| Salida desde pausa | 09:00 entrada, 13:00 pausa, 13:30 salida | **4 h** | pausa de 30 min |
| Jornada abierta | 09:00 entrada, sin salida | **provisional** hasta "ahora" | — |
| Cambio de mes | 31/01 22:00 → 01/02 06:00 | 8 h | 2 h en enero · 6 h en febrero |
| Bisiesto | 28/02/2028 23:00 → 29/02 07:00 | 8 h | 1 h · 7 h |
| Nocturnidad (franja 22:00–06:00) | 20:00 → 02:00 | 6 h totales, **4 h** nocturnas | — |

Dos vistas distintas y explicadas, para no contar dos veces:
- **fecha local de inicio**: agrupa la sesion completa en el dia en que empezo (vista
  "Mi jornada");
- **reparto por dia local**: distribuye los tramos trabajados entre los dias que cruza
  (informes de periodo).

Valores que son **distintos** y no se confunden: horas previstas, horas efectivas,
desviacion y horas extraordinarias propuestas. Una desviacion positiva **no** es
automaticamente hora extraordinaria: requiere clasificacion y revision humana. El sistema
no calcula plus de nocturnidad ni ningun importe salarial.

## Correcciones
El evento original nunca cambia. Una correccion aprobada genera filas en
`correction_effect` que forman la **capa efectiva**; el informe muestra original y
efectivo, con autor, fecha y motivo. La decision es append-only y unica por solicitud
(`correction_decision_uk`). Estado del modulo: esquema completo, logica **PENDIENTE**.

## Incidencias
Tipos: `JORNADA_ABIERTA`, `FALTA_ENTRADA`, `FALTA_SALIDA`, `PAUSA_INCOMPLETA`, `SOLAPE`,
`DESVIACION_TURNO`, `OFFLINE_DECLARADO`, `SECUENCIA_INVALIDA`. Clave de deduplicacion
`(tenant, empleado, tipo, referencia)` para que el job no duplique. Una incidencia es una
alerta informativa: no es sancion ni correccion automatica. Resolver o descartar exige
autor y motivo (`attendance_incident_resolution`). Estado: esquema completo, job
**PENDIENTE**.
