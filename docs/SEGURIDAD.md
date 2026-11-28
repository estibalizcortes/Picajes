# Seguridad

Este documento distingue tres cosas: lo **implementado y probado**, lo **implementado sin
probar** y lo **no hecho**. No se afirma ausencia de vulnerabilidades ni conformidad con
ninguna certificacion.

## Fronteras de confianza
```
navegador ──HTTPS──> BFF (Quarkus) ──> PostgreSQL (RLS)
                       │  └──────────> ficheros privados (informes)
                       └──OIDC──────> IdP        [NO DISPONIBLE: D-003]
quiosco (tablet) ────> BFF            [identidad tecnica separada por centro]
jobs internos ───────> BFF/BD         [privilegios minimos, auditados]
plataforma ──────────> solo tablas globales, repositorios separados
```

## Implementado y probado
| Control | Prueba |
|---|---|
| RLS con `FORCE` y politica en las 41 tablas con `tenant_id` | `todasLasTablasProtegidas`, `FlywayMigrationTest` |
| Sin tenant fijado no se devuelve ninguna fila | `sinTenantCeroFilas` |
| Tenant con formato invalido: error controlado, no acceso | `tenantInvalidoNoDaAcceso` |
| Escritura en otro tenant rechazada por `WITH CHECK` | `noSePuedeEscribirEnOtroTenant` |
| FK a un recurso de otra empresa rechazada por el motor | `fkCruzadaRechazada` |
| El pool no arrastra el tenant entre transacciones ni tras error | `poolNoArrastraTenant`, `tenantEsLocalALaTransaccion` |
| Evento original append-only por privilegios de tabla | `eventoOriginalEsAppendOnly` |
| El rol de aplicacion no tiene DDL ni puede desactivar RLS | `appNoTieneDdl` |
| El rol de aplicacion no es superusuario ni tiene `BYPASSRLS` | `appSinPrivilegiosDeEscape` |
| Autorizacion en servidor: 367 celdas rol x permiso | `AuthorizationServiceTest` |
| Prohibicion de autoaprobacion | `autoaprobacionDenegada` |
| Permiso reservado (editar original) denegado a todos | `nadieEditaElOriginal` |
| Empleado de otra empresa: 404 generico, sin confirmar existencia | `empleadoDeOtroTenant` |
| Idempotencia: doble clic no duplica; clave reusada con otra carga da 409 | `idempotenciaMismaCarga`, `idempotenciaCargaDistinta` |
| Carrera entre dos peticiones del mismo empleado | `dosClavesSimultaneas` |

## Implementado, NO probado todavia
- Cabecera `Cache-Control: no-store` y `correlationId` por peticion
  (`CorrelationIdFilter`): sin prueba de integracion HTTP.
- Formato de error estable sin stack traces (`ErrorMappers`): sin prueba HTTP.
- `IdentityConfigurationGuard`: la negativa a arrancar en `demo`/`prod-local` sin OIDC
  no se ha ejecutado.
- Limite de cuerpo de peticion (1 MB) y CORS cerrado: configurados, no verificados.
- Perfiles Compose y scripts PowerShell: escritos, **no ejecutados** (D-002, D-007).

## NO hecho (riesgo abierto y consciente)
1. **Autenticacion.** No hay login. Sin proveedor OIDC no hay sesion, CSRF, rotacion de
   sesion, MFA TOTP, bloqueo por intentos ni logout de servidor. Es el bloqueo principal
   (D-003) y la razon de que no haya interfaz de usuario.
2. **Quiosco y PIN.** El esquema reserva `employee_pin` con hash Argon2id y
   `punch_attempt` para el recuento, pero no hay implementacion de hashing, de bloqueo
   temporal (5 intentos / 15 min) ni de emparejamiento por codigo de un solo uso.
3. **Rate limiting** por identidad, dispositivo y endpoint.
4. **CSP, HSTS, cabeceras de seguridad y HTTPS local.**
5. **Escaneres.** No se han ejecutado analisis de dependencias con CVE, de secretos, ni
   pruebas dinamicas. El inventario de licencias si se ha generado (`LICENCIAS.md`).
6. **Informes y ficheros privados.** Sin implementar: no hay rutas de descarga que
   proteger todavia.
7. Checklist OWASP ASVS nivel 2: **no iniciado** como revision formal.

## Limite honesto de la inmutabilidad
El evento original resiste un fallo de la aplicacion porque el rol de runtime carece de
`UPDATE`/`DELETE`. **No** resiste a quien controla la infraestructura: con el rol
propietario o acceso al sistema de ficheros se puede alterar cualquier dato. Las
exportaciones incluiran manifiesto SHA-256 y metadatos de integridad, lo cual **no**
equivale a una firma electronica cualificada y no debe presentarse como tal.

## Secretos
Generados localmente en `infra/secrets/` (permisos 700, ignorado por Git) por
`scripts/db-local.sh provision` y `scripts/arrancar-local.ps1`. No hay ninguna contraseña
fija en el codigo ni en `application.properties`: todo llega por variable de entorno con
valor por defecto vacio. Las pruebas leen las credenciales de ese fichero local.
