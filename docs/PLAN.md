# Plan por fases

Puerta de calidad común a toda fase: compila, pruebas afectadas + regresión en verde,
hallazgos revisados, `ESTADO.md` y `EVIDENCIAS.md` actualizados. Una fase no se declara
terminada por tener código: necesita prueba ejecutada con evidencia.

| Fase | Alcance | Estado |
|---|---|---|
| 1 | Auditoría de entorno, memoria compacta, ER, matriz RBAC, contratos API iniciales, decisiones | TERMINADO |
| 2 | Esqueleto, migraciones, RLS + aislamiento probado, contexto de tenant, scripts, UI base | PARCIAL |
| 3 | Plataforma, empresas, licencias, cupos, personal, invitaciones, roles | PENDIENTE |
| 4 | Núcleo de fichaje online, quiosco, correcciones, incidencias, cálculo, informes legales | PARCIAL (dominio y comando de fichaje) |
| 5 | Turnos, vacaciones, bolsa, informes ampliados, notificaciones | PENDIENTE (esquema creado, sin lógica) |
| 6 | Soporte, landing privada, exportaciones avanzadas, offline declarado, accesibilidad | PENDIENTE |
| 7 | Dataset pueblo ficticio, E2E, carga, auditoría defensiva, restauración | PENDIENTE |
| 8 | Documentación final, revisión, demo, checklist de producción | PENDIENTE |

Prioridad explícita: fichaje → permisos → integridad → exportación → experiencia básica,
antes de cualquier módulo premium. Seguridad se implementa desde fase 2, no se aplaza.

## Bloqueos que condicionan el plan
- **Identidad (fase 2)**: sin Keycloak disponible en este entorno. Ver D-003. El resto de
  la fase 2 avanza porque el aislamiento y la autorización no dependen del IdP concreto.
- **Docker ausente**: Testcontainers, Mailpit y los perfiles Compose quedan escritos pero
  NO VERIFICADOS. Ver D-002.
