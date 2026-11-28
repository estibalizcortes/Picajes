# Jornada Local

Aplicacion web SaaS B2B privada de control horario y organizacion laboral para pymes
españolas. Nombre provisional; la marca se centraliza en configuracion.

> **Estado: PARCIAL y no apto para clientes reales.** Base de datos, aislamiento
> multiempresa, autorizacion y comando de fichaje implementados y probados (417 pruebas en
> verde). **Sin autenticacion y sin interfaz de usuario**: la fase de identidad esta
> bloqueada a la espera de aprobar un proveedor OIDC. Ver `docs/ESTADO.md`.

## Requisitos
| Herramienta | Version probada | Nota |
|---|---|---|
| JDK | 21 LTS | obligatorio |
| Maven | via `backend/mvnw` | no hace falta instalarlo |
| PostgreSQL | 16 | servidor local, en loopback |
| Node / npm | 22 / 10 | solo cuando exista el frontend |
| Runtime de contenedores | — | opcional; **no verificado** en este entorno |

## Puesta en marcha (Linux / contenedor de desarrollo)
```bash
scripts/db-local.sh start                  # arranca el clúster local
scripts/db-local.sh provision              # crea los roles y genera los secretos locales
scripts/db-local.sh create  jornada_dev
scripts/db-local.sh migrate jornada_dev
scripts/db-local.sh create  jornada_test   # necesarias para la suite
scripts/db-local.sh migrate jornada_test
scripts/db-local.sh create  jornada_demo

cd backend && ./mvnw -B test               # 417 pruebas contra PostgreSQL real
cd backend && ./mvnw quarkus:dev           # API en http://127.0.0.1:8080
```

## Puesta en marcha (Windows, maquina de la propietaria)
```powershell
.\scripts\arrancar-local.ps1 -Perfil dev   # NO VERIFICADO: probar antes de confiar
.\scripts\pruebas.ps1
.\scripts\parar-local.ps1  -Perfil dev
.\scripts\reset-demo.ps1   -Perfil demo    # DESTRUCTIVO: solo demo/test, pide confirmacion
```

## URLs locales
| Servicio | URL |
|---|---|
| API | http://127.0.0.1:8080 |
| OpenAPI | http://127.0.0.1:8080/q/openapi |
| Health | http://127.0.0.1:8080/q/health |
| Keycloak | http://127.0.0.1:8180 · **no instalado**, requiere aprobacion |
| Mailpit | http://127.0.0.1:8025 · **no instalado** |

Todo escucha solo en loopback. Nada se expone a Internet.

## Credenciales y secretos
No hay ninguna contraseña en el codigo. `scripts/db-local.sh provision` genera secretos
aleatorios en `infra/secrets/db.env` (permisos 600, ignorado por Git) y rota los de los
roles de base de datos de forma idempotente. Para **revocar** los secretos de demo: borrar
`infra/secrets/` y volver a ejecutar `provision`; las contraseñas anteriores dejan de ser
validas al rotarse los roles.

No hay credenciales de demo todavia porque no hay autenticacion (`docs/DECISIONES.md`
D-003). Todos los datos de prueba son sinteticos y los dominios de correo son `.test`.

## Estructura
```
backend/   API Quarkus, migraciones Flyway, 417 pruebas
frontend/  vacio (bloqueado por identidad)
infra/     Compose dev/test/demo/prod-local y secretos locales
scripts/   db-local.sh (Linux) y *.ps1 (Windows)
docs/      especificacion, arquitectura, permisos, dominio, seguridad, privacidad,
           licencias, estado, decisiones, pendientes y evidencias
tests/     e2e/ y load/ (vacios)
```

## Documentacion
Empezar por `docs/ESTADO.md` (donde esta el proyecto y cual es el siguiente paso) y
`CLAUDE.md` (invariantes y reglas de trabajo). Despues: `docs/ARQUITECTURA.md`,
`docs/PERMISOS.md`, `docs/DOMINIO.md`, `docs/SEGURIDAD.md`, `docs/PRIVACIDAD.md`,
`docs/LICENCIAS.md`, `docs/EVIDENCIAS.md`, `docs/PENDIENTES.md`, `docs/PRODUCCION.md`.

## Limites del producto
No reemplaza asesoria laboral ni nominas, no calcula salarios, no aplica sanciones, no
emite facturas fiscales, no incluye GPS continuo, biometria, fotografias ni ninguna medida
de vigilancia o puntuacion de productividad.
