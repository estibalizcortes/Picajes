# Decisiones de diseño

Formato: ID · decisión · motivo · alternativas · reversibilidad.

## D-001 · Versiones fijadas
Quarkus **3.40.1**, Java **21** (LTS, instalado), Maven Wrapper 3.9.11, PostgreSQL **16.15**,
Flyway (gestionado por el BOM de Quarkus), Angular **21.2.26** (línea LTS, standalone + signals).
Motivo: todo pinneado, sin `latest`, compatible con el entorno auditado. Se evita Quarkus 4.0.x
por ser rama recién publicada sin rodaje. Reversible: cambiar propiedades del `pom.xml`.

## D-002 · Sin daemon Docker en el entorno de desarrollo actual
`docker` CLI existe pero `/var/run/docker.sock` no. Consecuencias: **Testcontainers no se
puede usar**; los perfiles Compose (`dev/test/demo/prod-local`) y Mailpit se entregan escritos
pero marcados **NO VERIFICADOS**. Las pruebas de integración se ejecutan contra el clúster
PostgreSQL 16 local (`16/main`, loopback) sobre una base de datos dedicada que el script
recrea. Esto cumple el requisito de "no simular RLS con H2" porque el motor es PostgreSQL real.
Reversible: al disponer de daemon, activar el perfil Testcontainers ya previsto.

## D-003 · Fase de identidad BLOQUEADA (no se implementa login propio)
La especificación §2 exige OIDC (Keycloak) y prohíbe expresamente el fallback a autenticación
casera. Sin Docker no hay Keycloak. Decisión: se implementa toda la capa de **autorización**
(catálogo de permisos, ámbitos, resolución en servidor) y el contrato de sesión del BFF, pero
**no** se entrega ningún mecanismo de login. En `test` la identidad se inyecta mediante un
proveedor de pruebas que sólo existe en el classpath de test. La aplicación **se niega a
arrancar** en los perfiles `demo` y `prod-local` si no hay configuración OIDC válida.
Alternativas OIDC maduras para aprobación de la propietaria: Keycloak (Apache-2.0, contenedor
o distribución Quarkus), ORY Hydra (Apache-2.0) + proveedor de identidad, Authentik (MIT),
Zitadel (Apache-2.0). Requiere decisión humana: ninguna se instala sin autorización.

## D-004 · Deriva de tenant: `set_config` en la misma transacción
El tenant activo se fija con `select set_config('app.current_tenant', ?, true)` como primera
sentencia **dentro** de la transacción, nunca a nivel de sesión, para que el pool no arrastre
el valor entre peticiones (escenario TEN-04). Si falta o es inválido, las políticas RLS no
devuelven filas. Se prueba con conexión reutilizada tras error y tras rollback.

## D-005 · Inmutabilidad por privilegios, no por confianza en la aplicación
`punch_event`, `correction_decision` y `audit_event` conceden al rol de aplicación únicamente
`INSERT, SELECT`. `UPDATE`/`DELETE` fallan en el motor aunque el código tenga un fallo. Las
migraciones y la retención usan el rol propietario, nunca un endpoint de usuario. Esto **no**
es inmutabilidad absoluta: un administrador de infraestructura con el rol propietario puede
alterar datos. Documentado así en `SEGURIDAD.md`.

## D-006 · PK compuesta `(tenant_id, id)` y FK compuestas
Toda tabla empresarial tiene `PRIMARY KEY (tenant_id, id)` y las referencias internas usan
`FOREIGN KEY (tenant_id, x_id) REFERENCES x (tenant_id, id)`. Así una FK a un recurso de otra
empresa es imposible en el motor (TEN-05), no sólo improbable en el código.

## D-007 · Scripts duplicados bash + PowerShell
El entorno de desarrollo de la propietaria es Windows/PowerShell (lo pide la especificación);
este contenedor es Linux. Se entregan ambos juegos con el mismo contrato de comandos. Los
`.ps1` están escritos pero **NO VERIFICADOS** en este entorno: no hay PowerShell instalado y
no se instala nada global sin permiso.

## D-008 · Proyección de jornada como caché derivada, no como verdad
`work_session_projection` se reconstruye desde la secuencia efectiva (originales +
correcciones aprobadas). Es `UPDATE`-able por la aplicación a propósito: es caché. La verdad
está en los eventos. Cualquier discrepancia se resuelve reconstruyendo la proyección.

## D-009 · Estado de empleado con bloqueo de fila
El comando de fichaje serializa por empleado con `SELECT ... FOR UPDATE` sobre
`employee_attendance_state`, dentro de la misma transacción que inserta el evento. Dos claves
de idempotencia distintas en paralelo se serializan y sólo una transición válida se confirma
(ATT-05). Alternativa descartada: bloqueo optimista por versión, que obligaría a reintentos
en el cliente para un caso de uso con latencia objetivo <1 s.

## D-010 · Keycloak sobre JVM desde Maven Central (desbloquea D-003)
`keycloak.org` y GitHub Releases están bloqueados por el proxy del entorno, pero la
distribución oficial `org.keycloak:keycloak-quarkus-dist` (Apache-2.0) está en Maven
Central. `scripts/keycloak-local.sh up` la descarga y la arranca en `127.0.0.1:8081` sin
Docker. D-003 queda **resuelto**: la identidad usa OIDC real, sin login casero. Keycloak
26.8.2, `start-dev` con H2: válido para desarrollo; producción exige PostgreSQL y HTTPS.

## D-011 · Sesión del BFF en servidor, no en cookie
La cookie `q_session` contiene solo un identificador opaco de 256 bits. Los tokens OIDC
viven cifrados (AES-GCM, subclave derivada por HMAC) en `app_session`. Ventajas frente a
la cookie cifrada por defecto de Quarkus: el logout y la caducidad invalidan de verdad
(se borra la fila; reutilizar una cookie copiada no sirve) y el navegador nunca recibe un
token. Caducidad por inactividad 30 min y por antigüedad 12 h, configurables.
Coste: una lectura de BD por petición autenticada.

## D-012 · CSRF firmado ligado a la sesión + Origin + denegación por defecto
Token = HMAC-SHA256(clave de servidor, valor de la cookie de sesión). No se puede forjar ni
inyectando cookies desde un subdominio, y el de una sesión no vale en otra. Además se exige
`Origin` de una lista permitida. `ApiAuthFilter` deniega por defecto toda ruta `/api`
anónima salvo una lista blanca explícita, antes de validar el cuerpo. La primera
implementación del filtro CSRF **no se aplicaba** (comparaba `"api/"` con un path que
empieza por `/`): lo detectó la prueba E2E real, no la revisión de código.

## D-013 · El segundo factor se prueba con el claim `amr`, no con un flag guardado
Keycloak emite `acr=1` aunque se use OTP, así que `acr` no sirve. Se configura el mapper
`oidc-amr-mapper` y el autenticador OTP declara `otp`; la aplicación exige `amr ∋ otp`
**en esta sesión** para cualquier rol salvo TRABAJADOR (spec §2). Consecuencia verificada:
la sesión que *enrola* el TOTP no usa el código, así que sigue con `mfa=false` y el
siguiente login ya lo exige. Un usuario con TOTP enrolado que entra sin él no pasa.
