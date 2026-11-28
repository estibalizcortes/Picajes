# Jornada Local — memoria de proyecto

SaaS B2B privado de control horario para pymes españolas. Especificación única:
`docs/ESPECIFICACION-V4.md`. Este fichero sólo resume lo operativo.

## Invariantes (no negociables)
1. **Evento original inmutable.** `punch_event` y `correction_decision` son append-only:
   el rol de aplicación sólo tiene `INSERT`/`SELECT` por privilegios de tabla. Las
   correcciones crean capa efectiva, nunca modifican el original.
2. **Aislamiento por tenant en BD.** Toda tabla empresarial con `tenant_id`, RLS
   `ENABLE` + `FORCE`, políticas `USING` y `WITH CHECK`, PK compuesta `(tenant_id,id)`
   y FK compuestas. Sin `app.current_tenant` válido → 0 filas.
3. **Autorización en servidor, siempre.** La UI no es control de acceso. Cada endpoint
   comprueba permiso + ámbito (P/E/C/T/A). Denegación por defecto. Recurso ajeno → 404.
4. **Tiempo.** `TIMESTAMPTZ` UTC en BD, zona IANA por centro, duraciones en segundos
   enteros, dinero en céntimos. Nunca `float` en cálculo laboral. `Clock` inyectable.
5. **Una petición = un tenant.** Nunca dos tenants en la misma transacción.
6. **Sin autoaprobación.** El decisor de una corrección/ausencia no puede ser el
   beneficiario.
7. **Licencia no bloquea obligaciones legales.** Fichaje, consulta y exportación de
   registros funcionan en GRACE/RESTRICTED y tras cancelación acordada.
8. **Sin vigilancia.** Sin GPS continuo, biometría, fotos ni productividad. Sin
   DNI/IBAN/datos médicos en MVP.

## Arquitectura
Monorepo: `backend/` (Quarkus 3.40.1, Java 21, Hibernate ORM Panache, Flyway),
`frontend/` (Angular, standalone + signals, PWA), `infra/`, `scripts/`, `docs/`, `tests/`.
Monolito modular: `identity, tenancy, licensing, workforce, attendance, corrections,
scheduling, leave, reporting, notifications, audit, support, platform`.
BFF mismo origen: OIDC Authorization Code + PKCE en servidor, al navegador sólo cookie
de sesión HttpOnly. **Nunca** tokens en localStorage/URL/consola.
Dos roles de BD: `jornada_owner` (Flyway, DDL) y `jornada_app` (runtime, sin DDL, sin
BYPASSRLS, sin superuser).

## Estado del entorno de esta máquina
- Java 21.0.13, Maven 3.9.11, Node 22.23.5, npm 10.9.9, PostgreSQL 16.15.
- **Sin daemon Docker** → no Testcontainers, no Keycloak, no Mailpit en este contenedor.
  Integración contra clúster PostgreSQL local (`16/main`, loopback 5432).
- **Fase identidad BLOQUEADA** por ausencia de Keycloak (spec §2 prohíbe login casero
  como sustituto). Ver `docs/DECISIONES.md` D-003.

## Reglas de ejecución
- Iteración: inspección → cambio mínimo → compilar → probar de verdad → evidencia.
- No se escribe "probado" sin ejecución registrada en `docs/EVIDENCIAS.md`.
- Permitido (autorizado por la propietaria el 2026-11-28): commit y push a la rama de
  desarrollo `claude/new-session-jlaack`, abrir pull request hacia `main` y fusionarlo.
  Nunca push directo a `main`: siempre vía pull request.
- Un merge se hace sólo con la suite en verde y con las pruebas ejecutadas registradas
  en `docs/EVIDENCIAS.md`. Un merge no es un despliegue ni una autorización de venta.
- Prohibido: despliegue, publicación, exposición a Internet, reescritura de historia
  (reset, rebase, amend, force push), instalación global, activar servicios de pago,
  correos reales.
- Datos sólo sintéticos, dominios `.test`. Secretos aleatorios locales en
  `infra/secrets/` (ignorado por Git). Sin contraseñas fijas en código.
- Funcionalidad no terminada: deshabilitada y etiquetada, o fuera del menú. Sin botones
  decorativos.

## Comandos
```bash
scripts/db-local.sh start|stop|reset-test     # clúster local y BD de test
cd backend && ./mvnw -q verify                # compila + tests (dominio + RLS reales)
cd backend && ./mvnw quarkus:dev              # API en http://127.0.0.1:8080
cd frontend && npm start                      # UI en http://127.0.0.1:4200
```
En Windows (máquina de la propietaria): `scripts/*.ps1` equivalentes.

## Orden de precedencia ante contradicción
seguridad y obligaciones legales verificadas > invariantes > reglas de dominio y
permisos > funcionalidades > objetivos visuales.

## Documentación
`docs/PLAN.md` fases · `docs/ESTADO.md` punto de retomada · `docs/DECISIONES.md` ·
`docs/PENDIENTES.md` · `docs/EVIDENCIAS.md` pruebas ejecutadas ·
`docs/ARQUITECTURA.md` ER · `docs/PERMISOS.md` catálogo y matriz ·
`docs/DOMINIO.md` estados y ejemplos de cálculo · `docs/SEGURIDAD.md` ·
`docs/PRIVACIDAD.md` · `docs/PRODUCCION.md` · `docs/DEMO-COMERCIAL.md`.
