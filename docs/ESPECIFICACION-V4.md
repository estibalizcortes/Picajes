# JORNADA LOCAL — PROMPT MAESTRO V4
## Especificación funcional, comercial, técnica y de aceptación para Claude Code

Actúa como equipo autónomo de producto, arquitectura, desarrollo full-stack, QA y DevSecOps. Construye en el directorio de trabajo una aplicación web SaaS B2B privada de control horario y organización laboral para pymes españolas. El nombre provisional Jornada Local se centraliza en configuración de marca. El primer escenario comercial es una fábrica de 40 trabajadores, pero no crees software a medida de una marca real. El resultado debe ser un producto reutilizable, demostrable y mantenible, no una colección de pantallas de ejemplo.

Este documento es la especificación única y sustituye los prompts anteriores. No presupongas acceso a Daybreak, otros agentes, servicios de IA, cuentas externas ni APIs de pago. Usa Claude Code con la sesión ya disponible. No prometas ejecución asíncrona ni finalización si se agota el contexto. Implementa secuencialmente y deja estado reproducible. Una funcionalidad no se considera terminada hasta estar implementada, protegida en servidor y probada. Cuando haya una contradicción aplica este orden: seguridad y obligaciones legales verificadas > invariantes > reglas concretas de dominio y permisos > funcionalidades > objetivos visuales. Documenta cualquier decisión no especificada, conservando el comportamiento más restrictivo y reversible. No inventes normativa ni certificaciones.

## 0. Arranque, control de cambios y memoria

1. Inspecciona la ruta real, archivos incluidos ocultos, Git status y versiones de Windows, Java, Maven, Node, npm, Docker/Compose y PowerShell. No leas secretos de otras carpetas. Si hay un proyecto ajeno, detente sin modificarlo. Si existe Jornada Local, conserva y audita lo hecho: no regeneres sobre código funcional.
2. Crea `CLAUDE.md` (máximo 150 líneas): invariantes, arquitectura, reglas de ejecución, comandos, referencias a documentación. Crea `docs/PLAN.md`, `docs/ESTADO.md`, `docs/DECISIONES.md`, `docs/PENDIENTES.md` y `docs/EVIDENCIAS.md`. Estado incluye fase, último test, archivos relevantes, bloqueos y próximo comando reproducible. No vuelques este prompt entero en CLAUDE.md.
3. Cada iteración: inspección → cambio mínimo coherente → compilación → pruebas reales → corrección → repetición → evidencia. Actualiza estado al cerrar fase y antes de terminar. No emplees toda la primera sesión en documentación. No escribas que has probado algo si no ejecutaste la prueba.
4. No commit, push, repositorio remoto, publicación, apertura de firewall ni exposición a Internet. No instalaciones globales ni cambios del sistema sin permiso explícito. No scripts que eleven permisos, deshabiliten antivirus o borren información fuera del proyecto. Descarga dependencias públicas desde fuentes oficiales si el entorno lo permite; registra bloqueos y no uses sustitutos inseguros.
5. No actives facturación, cuentas de pago ni APIs de IA. Desarrollo y pruebas sin coste adicional de software. Antes de usar cualquier herramienta revisa sus condiciones de licencia para uso comercial, incluidas imágenes Docker y dependencias transitivas. PostgreSQL License, MIT, Apache 2.0 y BSD son ejemplos aceptables; otras licencias requieren evaluar obligaciones, no prohibirlas o aceptarlas ciegamente. Docker Desktop no se presume gratuito para toda empresa; si su licencia no encaja, documenta alternativas compatibles. Genera SBOM e inventario de licencias. No publiques datos reales ni credenciales.
6. Trabaja únicamente con usuarios sintéticos en local. Usa `.test`, direcciones inventadas y ningún nombre de Fitland. No incluyas contraseñas fijas en código. Genera secretos locales aleatorios ignorados por Git. En pruebas automáticas pueden existir credenciales efímeras generadas por el runner.

## 1. Producto, público objetivo y límites comerciales

Cliente comprador: dueño, gerente o responsable de RRHH de una pyme de 3 a 200 trabajadores. Usuario diario: operario, dependiente, camarero, conductor dentro de sus reglas sectoriales, administrativo o trabajador agrícola. Terceros: gestoría laboral, representante legal o auditor autorizado. No obligues a un trabajador a disponer de smartphone, email personal, ordenador propio o conocimientos técnicos. Ofrece terminal compartido sin instalar apps. El empleado no paga; contrata la empresa. La aplicación no reemplaza asesoría laboral ni nóminas, no calcula salarios ni aplica sanciones.

Segmentación y configuración por empresa (plantillas opcionales, no forks):

| Sector | Necesidad real | Configuración inicial sugerida |
|---|---|---|
| Fábrica / almacén | Entradas simultáneas, turnos, tablet común | Quiosco, turnos rotativos, equipos, descansos |
| Comercio | Apertura/cierre, sustituciones, varias tiendas | Turnos partidos, centros, vacaciones |
| Hostelería | Salidas después de medianoche, extras, descansos | Turnos nocturnos, bolsa de horas, cuadrantes |
| Taller / microempresa | Casi ninguna burocracia | Fichaje simple, un administrador, informe mensual |
| Agricultura | Temporeros, cuadrillas, altas masivas | Importación, contratos temporales, quiosco en base, incidencias por falta de conexión |
| Limpieza / servicios | Distintos lugares de trabajo | Asignación por centro/equipo, fichaje web móvil |
| Oficina | Flexibilidad y teletrabajo | Web móvil, horarios flexibles, calendario |

No incorpores por defecto funciones de vigilancia. No GPS continuo, biometría, fotos, capturas de pantalla, control de teclado o puntuación de productividad. No almacenes DNI/NIE, IBAN, diagnósticos ni partes médicos en MVP. No módulos de nómina, firma cualificada, control de acceso físico ni integraciones bancarias. No vendas disponibilidad 24/7, cumplimiento certificado o ausencia de vulnerabilidades sin evidencia. La demo y marketing permanecen privados.

## 2. Arquitectura cerrada

Monorepo `/backend`, `/frontend`, `/infra`, `/scripts`, `/docs`, `/tests`. Backend Java LTS 21+ con Quarkus, Maven Wrapper, Hibernate ORM/Panache, Bean Validation, REST JSON, OpenAPI; monolito modular (identity, tenancy, licensing, workforce, attendance, corrections, scheduling, leave, reporting, notifications, audit, support). PostgreSQL con Flyway; Keycloak local para OIDC; Angular 20+ standalone, signals, TypeScript estricto, SCSS, PWA. Fija versiones compatibles exactas después de auditar entorno, con lockfile y sin `latest`. No microservicios, Redis ni colas externas en MVP. Outbox persistente PostgreSQL para notificaciones y exportaciones; trabajos reintentables e idempotentes. Mailpit para dev/demo/test, adaptador SMTP configurable en futuro; nunca enviar correos reales en demo. Ficheros en volumen privado detrás de interfaz; ningún directorio público con informes.

Usa BFF mismo origen: Quarkus inicia OIDC Authorization Code + PKCE, tokens conservados del lado servidor o en mecanismo de sesión protegido y documentado; Angular solo recibe cookie de sesión HttpOnly, SameSite adecuada, Secure bajo HTTPS. Proteger mutaciones con CSRF, validar Origin, rotar sesión tras login y elevación, logout invalida servidor. Nada de tokens en localStorage/sessionStorage, URL o consola. En dev el proxy Angular simula mismo origen; en demo local y preproducción prueba HTTPS local con configuración explícita, sin desactivar validación de certificados globalmente. No fallback a autenticación casera. Si Keycloak no es viable, bloquea la fase de identidad y documenta alternativas OIDC maduras para aprobación; no reemplaces automáticamente por un login inseguro.

MFA TOTP obligatorio para owner, soporte, facturación, administrador empresa, RRHH, responsables, supervisor, planificador, asesoría, RLT, auditor y dirección. Trabajador web: contraseña gestionada por IdP, MFA opcional configurable; no permitir contraseña común. Recuperación por correo si dispone de él o reinicio individual asistido, con contraseña temporal y cambio obligado, sin que RRHH conozca la permanente. Username único global generado o configurable; email opcional, solo verificar y usar para recuperación si existe. Login central y selector de membresía; roles en BD de aplicación (no aceptar roles/tenant del navegador como verdad). No revelar existencia de usuarios en errores de login. Sesión personal 30 min inactividad, máximo 12 h, reautenticación para exportaciones sensibles/elevación; valores configurables por seguridad. Quiosco usa identidad técnica separada.

ID internos UUID (UUIDv7 si librería estable y compatible, UUIDv4 válido en caso contrario); UUID no sustituye autorización. `TIMESTAMPTZ` UTC, zona IANA por centro, `LocalDate` para fechas laborales, duraciones enteras en segundos, dinero en céntimos EUR y cantidades de vacaciones en fracciones exactas (BigDecimal o minutos/días según unidad de política). Hora de servidor sincronizada; Clock inyectable en tests. No floats en cálculos laborales ni monetarios.

Infra Docker Compose perfiles dev/test/demo/prod-local (prod-local valida configuración sin exponer Internet); bases/volúmenes/secretos separados y nombres de proyecto distintos. Nunca arranques demo contra base de datos real. PowerShell idempotente: arrancar-local, parar-local, pruebas, seed-demo, reset-demo, backup, restore; reset solo demo/test con confirmación y guardas por nombre. Puertos enlazados a loopback. `README` describe prerrequisitos, variables, URLs y credenciales generadas, y cómo revocar las demo.

## 3. Modelo de datos y aislamiento

Tablas globales: `identity`, `tenant`, `plan`, `plan_version`, `subscription`, `billing_entry`, `platform_role`, `platform_audit`, `support_grant`. Tablas con tenant obligatorio: `membership`, `role_assignment`, `custom_role`, `employee`, `employment_period`, `contract_schedule_version`, `center`, `team`, `team_assignment`, `center_assignment`, `device`, `employee_pin`, `punch_event`, `punch_attempt`, `work_session_projection`, `correction_request`, `correction_decision`, `attendance_incident`, `shift_template`, `shift_assignment`, `holiday_calendar`, `leave_policy_version`, `leave_balance_entry`, `leave_request`, `approval_delegation`, `notification`, `report_job`, `audit_event`, `outbox`, `retention_hold`. Nombres definitivos podrán variar, relaciones e invariantes no. Documenta ER y migraciones.

Cada trabajador es independiente de su cuenta: empleado con cuenta web, solo quiosco o ambos. Una identidad humana puede tener membresías en varias empresas; cada membresía puede vincularse a un empleado del mismo tenant. Una baja finaliza periodo de empleo sin borrar eventos y deshabilita credenciales de fichaje; recontratación nuevo periodo vinculado al empleado anterior. Cuenta de usuario e identidad laboral no se confunden con facturación. No duplicar empleado por recontratación sin validación.

Cada petición autenticada selecciona tenant activo validado en servidor y transacción. Una petición no accede a dos tenants; asesoría cambia contexto explícitamente. RLS en todas las tablas empresariales con `ENABLE` y `FORCE ROW LEVEL SECURITY`, políticas USING y WITH CHECK, clave foránea compuesta `(tenant_id,id)` para referencias internas, índices por tenant. Usuario de Flyway propietario separado; app sin superuser, sin BYPASSRLS, sin DDL ni rol propietario. `set_config('app.current_tenant', ..., true)` dentro de la misma transacción; ausencia o formato inválido deniega acceso. No concatenar SQL. Prueba pool reutilizado, jobs, errores, transacciones abortadas, exportación y referencia FK cruzada. Aplica aislamiento a archivos, cachés, jobs y notificaciones. Acceso global de plataforma mediante servicios/repositorios separados de datos laborales; no desactivar RLS en endpoints. Soporte temporal actúa bajo tenant concedido, con alcance explícito y auditoría.

Eventos originales: INSERT/SELECT únicamente para usuario runtime mediante privilegios de tabla; no UPDATE/DELETE ordinarios. Protege también decisiones de corrección y auditoría. Migraciones/retención privilegiadas separadas, jamás desde endpoint de usuario. No llamar inmutabilidad absoluta a la resistencia frente a administrador de infraestructura. Exportar manifiesto SHA-256 y metadatos de integridad; no equivale a firma cualificada.

## 4. Perfiles de usuario y menús exactos

El menú depende de rol, ámbito y módulos del plan, pero cada endpoint comprueba lo mismo de forma independiente. Las cuentas pueden tener roles acumulables dentro de su membresía, nunca por encima del alcance delegado. El rol no se concede automáticamente por ser empleado. Un administrador de empresa que también trabaja recibe TRABAJADOR explícito. No crear perfiles por sector. La empresa pequeña puede operar solo con EMPRESA_ADMIN y TRABAJADOR.

| Código | Quién | Menú principal | Ámbito y límites |
|---|---|---|---|
| PLATAFORMA_OWNER | Propietaria del SaaS | Resumen comercial, Empresas, Planes, Suscripciones, Facturación, Soporte, Seguridad, Auditoría plataforma | Metadatos de negocio, no fichajes ni nombres de plantilla por defecto |
| PLATAFORMA_BILLING | Colaborador comercial | Empresas (datos de contacto comercial), Suscripciones, Facturación | Solo datos comerciales; no conceder roles, exportar registros laborales ni conceder soporte |
| PLATAFORMA_SUPPORT | Soporte | Tickets, Estado técnico, Accesos autorizados | Diagnóstico técnico sin datos laborales; acceso temporal consentido por cliente, lectura mínima |
| EMPRESA_ADMIN | Dueño/gerente | Inicio, Personal, Centros, Equipos, Fichajes, Solicitudes, Turnos, Vacaciones, Informes, Usuarios, Dispositivos, Configuración, Suscripción | Toda su empresa, sin otros tenants ni modificar originales ni precios |
| RRHH | Personal laboral | Inicio, Personal, Fichajes, Incidencias, Solicitudes, Turnos, Vacaciones, Informes | Empresa o centros asignados; no licencias ni roles de administración |
| RESPONSABLE_CENTRO | Encargado fábrica/tienda | Mi centro, Personal de mi centro (consulta), Fichajes, Incidencias, Solicitudes, Cuadrante | Solo centros asignados; no contratos, permisos globales ni empleados ajenos |
| SUPERVISOR | Jefe de equipo/cuadrilla | Mi equipo, Estado de jornada, Incidencias, Solicitudes, Cuadrante (lectura) | Solo equipos asignados, aprobar si permiso delegado |
| PLANIFICADOR | Organizador de turnos | Cuadrantes, Plantillas, Disponibilidad, Alertas | Centros/equipos asignados; no correcciones ni gestión de licencias |
| TRABAJADOR | Empleado con acceso web | Mi jornada, Mi historial, Mis solicitudes, Mi cuadrante, Mis vacaciones, Mi perfil | Exclusivamente propios registros y solicitudes; no listado de otros empleados |
| ASESORIA_EXTERNA | Gestoría | Selector empresa, Informes autorizados, Descargas | Membresía individual revocable, periodos y centros autorizados, sin editar |
| RLT | Representación legal acreditada | Registros de jornada, Informes autorizados | Consulta/exportación de registros en alcance acreditado, sin datos accesorios |
| AUDITOR_INSPECCION | Auditor autorizado | Registros autorizados, Exportaciones | Acceso lectura temporal acotado y auditado; no presentar cuenta como inspección oficial automática |
| DIRECCION_LECTURA | Dirección de empresa | Indicadores, Resúmenes | Agregados de su empresa/centros; sin nombres ni detalle de solicitudes salvo rol separado |
| QUIOSCO_DEVICE | Tablet compartida | Identificación, Estado propio, Acción, Confirmación | Cuenta técnica centro único; nunca acceso a menú web o listados |
| SYSTEM_JOB | Procesos internos | Sin UI | Tareas específicas por tenant, privilegios mínimos, auditoría |

No todos tienen que existir en todas las empresas. ASESORIA/RLT/AUDITOR no deben consumir plaza de empleado cuando no están vinculados a un empleado activo. No fuerces contratar un plan superior para entregar registros legalmente exigibles: la empresa puede exportar y facilitar los registros aun sin habilitar una cuenta de tercero.

## 5. Matriz de autorización operativa

Definición de ámbitos: P=propio; E=equipo asignado; C=centro asignado; T=empresa completa; A=autorización documentada con periodo/centro; G=plataforma. `—` denegado. En RRHH y PLANIFICADOR usar ámbito asignado, nunca ampliar automáticamente a T. Si no consta asignación, denegar. Un permiso puede limitarse a un ámbito inferior, no extenderse. Los roles de plataforma no participan en esta tabla laboral; DENY por defecto. Implementa catálogo de permisos con código estable (ej. `attendance.read`, `attendance.request`, `attendance.approve`, `report.export`) y tabla de asignación, pruebas por cada celda. La tabla es la semántica mínima, no una sugerencia visual.

| Acción | Admin | RRHH | Resp. centro | Supervisor | Planif. | Trab. | Asesoría | RLT/Aud. | Dirección |
|---|---|---|---|---|---|---|---|---|---|
| Consultar directorio básico | T | T/C | C | E | C/E | P | — | — | — |
| Alta/baja empleado | T | T/C | — | — | — | — | — | — | — |
| Editar condiciones/contrato | T | T/C | — | — | — | — | — | — | — |
| Asignar centro/equipo | T | T/C | C* | — | — | — | — | — | — |
| Importar CSV de personal | T | T/C | — | — | — | — | — | — | — |
| Configurar centros/equipos | T | — | — | — | — | — | — | — | — |
| Invitar/revocar roles | T | trabajador* | — | — | — | — | — | — | — |
| Vincular/desactivar quiosco | T | — | — | — | — | — | — | — | — |
| Resetear PIN empleado | T | T/C | C* | — | — | P* | — | — | — |
| Registrar fichaje personal | P* | P* | P* | P* | P* | P | — | — | — |
| Ver originales y efectivos | T | T/C | C | E | — | P | A | A | — |
| Solicitar corrección | T | T/C | C | E | — | P | — | — | — |
| Aprobar/rechazar corrección | T* | T/C* | C* | E* | — | — | — | — | — |
| Resolver incidencia | T | T/C | C | E* | — | — | — | — | — |
| Editar evento original | — | — | — | — | — | — | — | — | — |
| Gestionar plantilla turnos | T | T/C | C* | — | C/E | — | — | — | — |
| Publicar cuadrante | T | T/C | C* | — | C/E | — | — | — | — |
| Consultar cuadrante | T | T/C | C | E | C/E | P | — | — | — |
| Configurar política vacaciones | T | T/C* | — | — | — | — | — | — | — |
| Solicitar ausencia propia | P* | P* | P* | P* | P* | P | — | — | — |
| Aprobar/rechazar ausencia | T* | T/C* | C* | E* | — | — | — | — | — |
| Ver saldo de vacaciones | T | T/C | C | E | disponibilidad* | P | — | — | — |
| Ajustar saldo con motivo | T | T/C | — | — | — | — | — | — | — |
| Exportar registros legales | T | T/C | C* | E* | — | P | A | A | — |
| Consultar estadísticas | T | T/C | C | E | C/E* | P | — | — | T/C |
| Descargar informe propio | P* | P* | P* | P* | P* | P | — | — | — |
| Configurar políticas horarias | T | T/C* | — | — | — | — | — | — | — |
| Consultar auditoría empresarial | T | T/C* | — | — | — | — | — | — | — |
| Consultar/solicitar plan | T | — | — | — | — | — | — | — | — |
| Cancelar suscripción (solicitar) | T | — | — | — | — | — | — | — | — |
| Autorizar soporte temporal | T | — | — | — | — | — | — | — | — |

Reglas de asteriscos: fichar y solicitar ausencia propia requiere empleado vinculado y activo; consultar/exportar histórico propio también se permite a ex empleados con autorización de lectura vigente. Asignación por responsable solo miembros ya adscritos a su centro y equipos del mismo centro. RRHH invita trabajadores o resetea credenciales, no roles administrativos. Reset propio exige autenticación reforzada y nuevo PIN; responsable solo si delegado. Planificador ve disponibilidad y restricciones del turno, no motivo de ausencia ni diagnóstico. Aprobaciones, exportaciones de encargados, publicaciones, políticas y permisos sensibles exigen permiso específico delegado (default no para responsable/supervisor; RRHH sí correcciones y ausencias dentro de ámbito). Dirección ve agregados, sin drilldown a fichajes. Cualquier consulta individual verifica pertenencia histórica del empleado al alcance en la fecha del registro; un cambio de centro no concede acceso retroactivo al anterior. El trabajador siempre puede obtener su propio registro histórico mediante cuenta de consulta o entrega de empresa.

Reglas adicionales: ningún usuario concede permisos que no posee ni ámbito superior; roles de plataforma nunca delegables por empresa; crear roles personalizados solo plan Empresa; roles personalizados no incluyen permisos reservados (aprobar propia corrección, editar original, acceder a otro tenant, cambiar precio). Revocación inmediata en servidor, incluso si sesión OIDC sigue vigente. Prohibido autoaprobar correcciones y ausencias personales: si no hay segundo revisor, queda pendiente y se muestra al administrador que debe designar un revisor autorizado independiente; no crear cuentas ficticias para aprobar. Una corrección excepcional en microempresa sin revisor requiere proceso externo documentado y no se marca aprobada por el solicitante. Toda denegación devuelve error genérico (404 para recurso ajeno cuando corresponda) sin confirmar existencia.

## 6. Pantallas por usuario y criterios UX

Aplicación en español, móvil primero, WCAG 2.2 AA como objetivo comprobable (teclado, foco visible, contraste, labels, lectores de pantalla, reducción movimiento); no afirmar conformidad sin auditoría. Tema claro/oscuro con preferencia. Usa botones reales y textos inequívocos; no placeholders de métricas ni links falsos. Todo listado con estados vacío, cargando, error, sin permiso, paginación y filtros. Mostrar fechas en zona del centro, indicando zona al exportar. Los cambios destructivos o con efectos laborales muestran confirmación y motivo. Navegación móvil de trabajador: Jornada, Historial, Solicitudes, Más.

### 6.1 Trabajador
- Mi jornada: estado actual (sin jornada / trabajando / en pausa), hora real confirmada del último evento, tiempo efectivo acumulado orientativo, centro permitido y siguiente acción válida. Botones grandes Entrar, Iniciar pausa, Finalizar pausa, Salir según estado. Fichaje confirmado por servidor con hora y referencia. No mostrar éxito antes de respuesta; distinguir error, pendiente e confirmado. No bloquear salida por turno previsto o exceso de horas.
- Historial: selector día/semana/mes; originales y efectivos diferenciados, jornada abierta sin total definitivo, incidencias y correcciones; botón Descargar mis registros y Solicitar corrección por día/evento.
- Solicitudes: tipo, fechas, motivo limitado, estado, resolutor, fecha de decisión, rechazo motivado; crear y cancelar pendientes propias. No editar una solicitud aprobada; iniciar rectificación.
- Cuadrante: próximos turnos publicados, centro, hora inicio/fin, pausas previstas; versiones y avisos de cambio. Vacaciones: saldo inicial, devengado, aprobado/consumido, solicitado pendiente, disponible proyectado; aclarar unidad. Perfil: preferencias, cambio de credenciales, zona/idioma, acceso a información de privacidad. No mostrar salarios ni datos de compañeros.

### 6.2 Quiosco
Pantalla a pantalla: identificación código + PIN → tras validación mostrar nombre abreviado propio y estado propio → seleccionar acción válida → confirmación servidor durante 3 segundos → borrar estado y volver a identificación. Timeout de 30 segundos, sin historial ni selector de plantilla. El terminal pertenece a centro y solo puede fichar empleados activos adscritos. Errores PIN genéricos; 5 intentos por empleado/dispositivo en 15 minutos provoca bloqueo temporal de 15 minutos, además limitación por dispositivo y monitorización; evitar bloqueo global de todos los trabajadores por un único usuario. PIN de 6 dígitos aleatorio, Argon2id/BCrypt con sal y secreto de servidor separado; no guardar PIN claro ni mostrar PIN anterior. Reset por autorizado genera PIN temporal y entrega individual. Emparejamiento mediante código de un uso de 10 minutos creado por admin; credencial revocable y rotación. No dejar sesión admin en tablet. No exponer token de quiosco a logs.

### 6.3 Administrador empresa y RRHH
Dashboard: empleados activos, personas trabajando/pausa, jornadas abiertas anómalas, incidencias por resolver, ausencias próximas, solicitudes pendientes. Mostrar fecha de cálculo y solo datos en alcance; separar estado de fichaje de presencia física. No etiquetar como ausente a quien no tiene turno previsto. Menú Personal: lista buscable por código/nombre/estado/centro/equipo, alta con vista previa y validación de cupo, ficha con periodos de empleo, horario/política versionados, credenciales, histórico y baja. Formularios: nombre visible, código, fecha de alta, centro, equipo opcional, horas pactadas y modalidad; email opcional. Importación CSV: descargar plantilla, subir, previsualizar errores fila a fila, confirmar transacción atómica; no guardar importación si supera cupo ni si hay filas inválidas; devolver errores sin volcar datos a logs. Centros: nombre, zona, horario/política, terminales, estado activo. Equipos: nombre, centro, responsables, historial asignaciones. No eliminar centros referenciados; archivar.

Pantalla Fichajes: filtros persona/periodo/centro/incidencia; línea temporal original/efectiva; exportar; abrir corrección con motivo. Bandeja de solicitudes: tipo/estado/fecha, detalle, comparativa antes/después, aprobar/rechazar motivado y aviso al empleado. Cuadrantes: semana/mes, asignación individual o por plantilla, borrador, detectar solape y alerta de descanso, publicar versión, notificar cambios. Vacaciones: calendario por equipos sin exponer motivos sensibles, saldos, ajustes justificados. Informes: periodo, ámbito, formato, previsualización, generación, descarga segura. Configuración: reglas versionadas y fecha efectiva, métodos de fichaje por centro, notificaciones, roles y usuarios según permiso, suscripción (solo admin).

### 6.4 Responsables, supervisor y planificador
Responsable: dashboard del centro, estado de jornada de empleados adscritos, fichajes del ámbito, incidencias, bandeja de aprobaciones si delegadas, cuadrante. Supervisor: equivalente únicamente de equipo, sin datos contractuales, sin exportaciones por defecto. Planificador: calendario de disponibilidad, plantillas, publicación de turnos; nunca ficha ni aprueba ausencias en nombre de otros; ver indisponibilidad, no motivo. Toda vista debe ocultar resultados fuera de ámbito antes de paginar o agregar.

### 6.5 Asesoría, RLT, auditor, dirección
Asesoría: selector de empresas autorizadas (una activa), listado de informes con fechas, centros y alcance, exportación con caducidad; sin listado de secretos, PIN, salarios ni mutaciones laborales. RLT/auditor: solo registros y exportaciones concedidas, finalidad y periodo claros; acceso acreditado por empresa y revisado, revocable. El acceso de autoridades por otros canales no se condiciona a crear cuenta. Dirección: KPI agregados (horas previstas/efectivas, incidencias abiertas, absentismo por categoría agregada solo si permitido); no exponer datos de grupos demasiado pequeños por defecto (mínimo 5 para desglose sensible), sin ranking de trabajadores.

### 6.6 Plataforma y comercial
Owner: empresas (crear, activar, suspender, finalizar), contacto comercial, número de empleados activos y centros (agregado), plan actual, expiración, estado, histórico de cambios, tickets y métricas de salud. Sin botón de suplantar usuario. Facturación: entradas manuales con periodo, importe, IVA parametrizado, referencia, estado pendiente/cobrado/anulado; no emitir factura fiscal válida sin módulo verificado. Soporte: tickets con asunto, categoría, texto sin datos sensibles, estado ABIERTO/EN_CURSO/RESUELTO/CERRADO, mensajes, auditoría; acceso técnico excepcional requiere solicitud de alcance, motivo, autorización admin empresa, MFA, máximo 60 min, lectura limitada, revocación y registro de acciones. No acceso rutinario a eventos ni posibilidad de editar originales. Seguridad plataforma: lista de accesos temporales, revocación, indicadores de fallos de login agregados, auditoría. Facturación no puede abrir acceso técnico.

Landing privada demo: producto, casos de uso, planes, preguntas frecuentes, solicitar demostración, entrar. No marcas reales, reseñas inventadas, insignias de certificación o pago externo. Solicitud de demo genera lead local con nombre empresa, contacto y email comercial, consentimiento/aviso informativo donde proceda, estado comercial. No registro público autoservicio hasta aprobación de despliegue. Alta real la inicia owner tras aceptación contractual.

## 7. Licencias, contratación y ciclo de vida exactos

Planes configurables y versionados. Precios iniciales orientativos sin IVA: Esencial 25 €/mes (15 empleados activos, 1 centro activo); Profesional 60 €/mes (50, 3); Empresa 120 €/mes (200, 10). El owner modifica precio/cupos de versiones futuras sin alterar acuerdos anteriores. La identidad técnica y los usuarios no empleados no consumen plazas de empleado. Un empleado activo se cuenta una vez aunque tenga varios centros, contratos o roles; bajas no cuentan, historial se conserva. Centro archivado no cuenta. Altas masivas y reactivaciones con bloqueo transaccional del tenant/suscripción para impedir carreras. Plan Empresa permite roles personalizados; todos los planes disponen de captura de fichajes, historial, correcciones, consulta/exportación legal y quiosco básico (1 terminal por centro activo incluido; adicionales por plan: Profesional hasta 3 por centro, Empresa hasta 5). Se incluye quiosco básico en Esencial para no discriminar a plantilla sin móvil. Profesional añade planificación, vacaciones, bolsa y reportes avanzados; Empresa añade roles personalizados, multicentro avanzado y reportes agregados. API futura no anunciada como implementada.

| Estado | Acceso | Transición |
|---|---|---|
| TRIAL | Profesional temporal 30 días con cupos correspondientes | Alta owner, fechas explícitas; pasa a ACTIVE tras registro manual de contratación, o GRACE al vencer |
| ACTIVE | Módulos contratados y cuotas | Renovación manual registrada; si vence sin renovación GRACE |
| GRACE | Funciones existentes, aviso admin, sin nuevas altas por encima del cupo ni cambios de plan que agraven impago | 15 días naturales desde vencimiento; vuelve ACTIVE tras regularizar; luego RESTRICTED |
| RESTRICTED | Fichajes esenciales, correcciones, consulta/exportación legal, acceso a datos existentes; deshabilitar creación de turnos premium/altas y otras nuevas funciones no esenciales; avisos | Tras regularización ACTIVE; cancelación solo procedimiento de cierre, no automática |
| CANCELLED | Servicio operativo cerrado después de fecha acordada y entrega; acceso histórico de lectura/exportación autorizado durante transición o canal alternativo de entrega según contrato | Owner registra cancelación, fecha, confirmación de entrega y responsable; nunca borrar por impago |

Cierre: permitir exportar todos los registros legales con originales, decisiones, zona y metadatos, listado de empleados identificables según contrato, informes y datos de empresa en formatos abiertos. Exportación verificada con recuento y checksum, confirmar recepción sin exigir renunciar derechos. Cliente debe disponer de sistema alternativo al terminar captura; si no está acordado, seguir RESTRICTED y escalado humano, no cerrar automáticamente. Retención y devolución/borrado posterior según instrucciones del responsable, obligaciones y contrato, no guardar todo indefinidamente. El admin solicita cambio de plan; owner aprueba fecha efectiva. Downgrade por debajo de cupo: mostrar exceso, preservar todos los activos e histórico, bloquear nuevas altas/centros hasta ajustar; no dar de baja personas automáticamente ni impedir fichaje a empleados existentes. No cobrar ni simular pago real. El sistema genera referencia interna, no pasarela. Todos los cambios llevan actor, antes/después y motivo. Estado calculado con Clock inyectable, job idempotente y evaluación en servidor al acceder.

## 8. Registro horario: estados, concurrencia y correcciones

Estados por empleado: `FUERA`, `TRABAJANDO`, `PAUSA`. Eventos válidos: FUERA + ENTRADA → TRABAJANDO; TRABAJANDO + INICIO_PAUSA → PAUSA; PAUSA + FIN_PAUSA → TRABAJANDO; TRABAJANDO + SALIDA → FUERA; PAUSA + SALIDA → FUERA, terminando pausa a la hora real de salida (sin inventar FIN_PAUSA). Todas las demás combinaciones se rechazan con 409 y estado actual. No autocerrar por medianoche, fin de turno, licencia o desconexión. Varias entradas/salidas el mismo día permitidas. Centro se captura por evento y sesión; cambio de centro requiere cerrar sesión y abrir nueva, no dos jornadas abiertas. Teletrabajo es modalidad declarada/configurada, no GPS. Pausas clasificadas remuneradas/no remuneradas por política de versión aplicable, con valor por defecto definido por empresa; no imputar automáticamente pausa que no existe. No negar ficha de salida por ausencia de plan o pausa irregular.

Comando `POST /api/attendance/events`: tenant de sesión, empleado propio (o del quiosco autenticado), action, centro permitido, idempotencyKey UUID, origen WEB/QUIOSCO. Servidor valida identidad, empleado y periodo activo, autorización, estado, centro, licencia esencial; toma timestamp de servidor, serializa operaciones por empleado/tenant en una única transacción (bloqueo fila estado), inserta evento original y actualiza proyección, outbox, auditoría. Idempotencia única por tenant/actor/clave: misma carga devuelve resultado original; carga distinta con misma clave 409. Dos solicitudes con claves diferentes simultáneas se serializan; solo transición válida confirma. La respuesta incluye eventoId, estado, hora, zona, referencia, último evento, versión. No aceptar employee_id de otro empleado en API web. No registrar intentos de PIN claro. Datos originales incluyen actor, canal, hora servidor, zona del centro en ese instante, correlation id y versión de política.

Offline: por seguridad, MVP no confirma fichajes sin servidor y no autentica PIN offline de quiosco. En quiosco sin red, pantalla «Sin conexión: fichaje no registrado. Avise al responsable» y procedimiento de contingencia manual. En web personal previamente autenticada, permitir cola local opcional solo si se puede vincular de forma segura a identidad/tenant de sesión; almacena mínimo (UUID, acción, hora declarada dispositivo, centro, estado), nunca PIN, token, nombres ni informe. Caduca tras 24 h; tras reconexión y autenticación de misma cuenta envía como `OFFLINE_DECLARADO` pendiente de revisión; servidor guarda `received_at` real y `claimed_at` no confiable; no inserta como evento online confirmado. Si no se puede garantizar protección/identidad en equipo compartido, deshabilita cola, usa contingencia manual y documenta. No borrar silenciosamente cola pendiente en logout: avisa y ofrece registrar incidencia/contingencia; purga tras confirmación o expiración documentada. No Background Sync obligatorio (iOS puede no soportarlo); sincronizar al abrir/reconectar. Resolver reintento con idempotencia. Desfase >5 min respecto a referencia verificable o evento fuera de secuencia genera alerta, nunca tratar reloj local como evidencia definitiva. Aprobación de corrección offline crea registro efectivo auditado sin sustituir el original.

Incidencias: tipo JORNADA_ABIERTA (supera umbral configurable, ejemplo 16h), FALTA_ENTRADA/SALIDA, PAUSA_INCOMPLETA, SOLAPE, DESVIACION_TURNO, OFFLINE_DECLARADO, SECUENCIA_INVALIDA; estados ABIERTA, EN_REVISION, RESUELTA, DESCARTADA_CON_MOTIVO. Una alerta no es sanción ni corrección automática. El job no duplica incidencias (clave por empleado/tipo/referencia). Bandeja ordena por antigüedad y severidad informativa.

Correcciones: solicitud identifica evento o hueco, tipo INSERTAR_EVENTO/RECTIFICAR_HORA/ANULAR_EFECTO, motivo obligatorio, hora/acción/centro propuestos, versión de proyección esperada. Original intacto. Estados PENDIENTE, APROBADA, RECHAZADA, CANCELADA; decisión con autor distinto del empleado beneficiario; si el solicitante actúa en nombre de otra persona, se admite aprobación por el mismo gestor solo si política de doble revisión no lo prohíbe y no es beneficiario, comentario y fecha. No modificar solicitud aprobada; nueva solicitud referenciando la anterior. Al aprobar bloquea empleado, comprueba versión, reconstruye secuencia efectiva, valida solapes/estado y registra decisión append-only. Si conflicto, 409 y reabrir revisión, no aplicar parcial. El informe muestra original, efectivo, autor/fecha y motivo limitado al ámbito autorizado. Trabajador recibe notificación de aprobación/rechazo. Cierre mensual opcional marca revisión, no impide rectificar por procedimiento auditado.

## 9. Planificación, contratos, vacaciones y cálculo laboral

### 9.1 Condiciones laborales y reglas versionadas

Cada periodo de empleo contiene fecha de inicio inclusiva y fin exclusiva opcional; no permitir solapamientos para un mismo empleado en MVP. Condiciones versionadas por fecha efectiva: jornada completa/parcial, minutos pactados por semana, distribución semanal opcional, calendario de festivos, zona, centro, política de pausas y vacaciones. No asumir que todas las jornadas son de ocho horas. Para trabajadores sin horario fijo, horas previstas se obtienen del cuadrante publicado o quedan desconocidas; no rellenar con cero. Guardar la versión usada en cálculo y reproducir resultados históricos. No cambiar pasado al editar política futura. Cambio retroactivo solo operación autorizada con motivo y recálculo explícito. No interpretar automáticamente convenios colectivos: empresa/asesoría configura sus reglas y verifica resultados. Mostrar alertas informativas, no certificación jurídica. No permitir que configurar una regla suprima registros originales.

### 9.2 Cuadrantes

Plantilla: etiqueta, centro, hora inicio/fin local, desplazamiento de día de fin (0/1), descansos previstos con tipo remunerado/no remunerado. Asignación individual a empleado y fecha de comienzo, versión de contrato/política. Estados BORRADOR, PUBLICADO, SUSTITUIDO, CANCELADO; solo PUBLICADO vigente es visible al trabajador. Validar solapes entre asignaciones en UTC, pertenencia vigente a centro, ausencia aprobada, duración positiva. Alertas de descanso y horas según política; diferenciar errores estructurales bloqueantes de alertas laborales que requieren revisión y motivo. En horas locales inexistentes o ambiguas por DST, exigir selección explícita del instante/offset; nunca elegir arbitrariamente. Publicación de lote atómica y notificación idempotente. Modificación de cuadrante publicado crea versión y avisa afectados, no cambia fichajes. Plantillas rotativas (ciclo configurable de 1–8 semanas), copiar semana y asignar por equipo; no construir optimizador automático en MVP. Exportación de cuadrante con fechas, centros y zona.

### 9.3 Ausencias y vacaciones

Tipos configurables: VACACIONES, PERMISO_RETRIBUIDO, PERMISO_NO_RETRIBUIDO, AUSENCIA_JUSTIFICADA, OTRA; categorías sin diagnóstico. Cada tipo define si descuenta saldo, unidad (días laborables, días naturales o minutos), requiere aprobación y permite fracción; nunca mezclar días naturales y laborables en un saldo. Política anual versionada define derecho, periodo de devengo, prorrateo por alta/baja, reglas de arrastre y caducidad; valores iniciales de demo son ficticios y editables, no universales. Utilizar libro mayor `leave_balance_entry` (devengo, consumo, ajuste, reversión, arrastre), identificadores idempotentes, ajuste con motivo. No almacenar justificantes médicos. Si una empresa precisa documentos de otra naturaleza, fase posterior con evaluación de privacidad.

Solicitud: empleado, tipo, fecha/intervalo y fracción, motivo opcional limitado (mostrar «no incluyas información médica»); detectar fecha pasada, duplicidad, solape y saldo insuficiente, mostrar responsable de aprobación. Estado PENDIENTE, APROBADA, RECHAZADA, CANCELADA; aprobación comprueba de nuevo saldo bajo bloqueo transaccional y solape, registra consumo una vez y notifica. Dos solicitudes concurrentes no pueden consumir el mismo saldo. Cancelar aprobada exige reversión autorizada, no borrar. Si turno coincide con vacaciones, advertir planificador y solicitar ajuste; no borrar ni modificar fichajes reales. La ausencia no crea fichajes ficticios. Calendario colectivo muestra indisponibilidad y solo datos necesarios al planificador. Para solicitudes futuras, saldo proyectado separado del actual.

### 9.4 Cálculo de jornada

Fuente única: secuencia efectiva de eventos originales + correcciones aprobadas. Emparejar entradas/salidas, segmentos de pausa, excluir pausa no remunerada e incluir remunerada según política registrada. Una jornada abierta muestra total provisional separado de cierres definitivos; no asumir salida al fin de turno. Duración = diferencia entre instantes UTC, sin restar horas locales ni aplicar redondeos. Presentación HH:mm:ss o HH:mm con precisión original conservada; redondeo de presentación no altera cálculo. Agrupar sesión por fecha local de inicio para vista de jornada, y distribuir segmentos por límites de día/mes local para informes de periodo; explicar ambas vistas y evitar doble conteo. Ejemplo: 22:00 del día 10 a 06:00 del día 11, sin DST y sin pausa: sesión 8h, 2h día 10 y 6h día 11. Con pausa no remunerada 01:00–01:30: 7h30 total. Con cambio horario nocturno sumar tiempo real (en Europe/Madrid 22:00–06:00 en noche de adelanto = 7h; de retraso = 9h, sin pausa). Guardar centro/zona original de eventos y aplicar reglas vigentes por segmento. Nocturnidad: minutos en franja configurada, por defecto demo 22:00–06:00; no calcular plus salarial. Horas previstas, efectivas, desviación y extras propuestas son valores distintos. No llamar automáticamente hora extraordinaria a toda desviación positiva; requiere clasificación/revisión humana, diferenciar complementarias cuando proceda y no compensar nóminas. Bolsa: movimientos auditados (devengo/revisión/compensación/ajuste), no modificar saldos a mano sin asiento; conservar precisión. Cambios de contrato a mitad de mes se aplican por periodo vigente. Test con jornadas partidas, nocturnas, varios centros, cambio de mes/año, bisiesto y DST.

## 10. Informes, notificaciones y privacidad

Informes disponibles en todos los planes: registro diario individual (inicio/fin, pausas registradas, duración, zona, originales/correcciones), registro por empresa/centro autorizado, historial propio y resumen mensual para facilitar revisión de jornada; formatos PDF legible, CSV UTF-8 y XLSX. Profesional: previstos vs efectivos, incidencias, ausencias, cuadrantes, bolsa; Empresa: multicentro y tendencias agregadas. No bloquear informe legal por licencia, impago ni ausencia de módulo avanzado. Un informe no incluye datos de terceros fuera del ámbito. Si exporta rango, filtrar por ámbito y periodo en SQL antes de agrupar. No incluir PIN, secretos, email personal, motivos sensibles ni metadatos de seguridad innecesarios. Indicar empresa, periodo, momento de generación, zona(s), versión, criterio de cálculo, totales provisionales y correcciones. Para CSV y XLSX impedir interpretación como fórmula de entradas textuales (`=`, `+`, `-`, `@`, tab, retorno y variantes): sanitizar texto sin alterar valores numéricos tipados, conservar dato original en BD. PDF con fuente redistribuible, paginación y cabeceras. No transmitir datos a servicios externos.

Exportaciones grandes mediante job persistente con estados QUEUED/RUNNING/READY/FAILED/EXPIRED; comprobar autorización al crear, ejecutar y descargar. Job vinculado a tenant, identidad, alcance y filtros; si permiso revocado, abortar/inutilizar descarga. Archivo privado, nombre generado, validación de ruta, checksum, expiración 24h por defecto, descarga autenticada y no URL pública. Informes de plataforma solo métricas comerciales, no registros laborales. Guardar auditoría de exportaciones. Purga segura de temporales con plazo definido.

Notificaciones internas: solicitud creada/resuelta, turno publicado/modificado, jornada abierta, licencia próxima a vencer (solo admin y plataforma), autorización soporte. Campana con leídas/no leídas, preferencia no desactiva avisos críticos del servicio, sin datos sensibles en asunto/email. Mailpit recibe correos de prueba `.test` exclusivamente. En producción futura el correo real será adaptador aprobado y la configuración no enviará nada por defecto. Outbox transaccional, reintentos limitados con backoff y estado error, sin duplicados al reiniciar. Sin push externo, SMS o WhatsApp en MVP.

Privacidad y legal: aplicar minimización y control de finalidad. La empresa es normalmente responsable del tratamiento de los datos laborales y la proveedora SaaS encargada, con contrato conforme al RGPD; determinar separadamente datos comerciales propios. Crear borradores de aviso informativo, contrato de encargo art. 28, inventario de datos/finalidades/base, plazos de retención, subencargados, derechos, procedimiento de incidentes y salida. No presentar borradores como asesoramiento jurídico definitivo. Registro art. 34.9 ET: inicio y fin concretos, conservación 4 años, disponibilidad para trabajadores, RLT e Inspección. Pausas necesarias para cálculo fiable según política y normas aplicables; no afirmar que dicho artículo exige literalmente cada pausa. Verificar normativa vigente y reglas de tiempo parcial/horas extra/sector antes de producción, no inventar obligaciones futuras. Configuración de retención: registros legales al menos cuatro años desde la fecha de registro correspondiente y conservación adicional únicamente por obligación/retención legal documentada; otros datos con plazo proporcional y configurable bajo instrucciones del responsable. Una solicitud de supresión no elimina automáticamente registros sujetos a obligación; gestionar y documentar decisión. Baja de empleado no elimina registros. Acceso histórico por cuenta de lectura si habilitada o entrega verificada por empresa. Retención privilegiada con aprobación, listado previo, auditoría, control de bloqueos legales y tratamiento de copias de seguridad; no endpoint de borrado masivo. Incidentes: documentar detección, alcance, contención, notificación al cliente sin demora indebida, revisión de obligaciones de comunicación por responsable. No incluir datos reales en tickets de demo.

Referencias oficiales que deben contrastarse antes de producción: Estatuto de los Trabajadores, https://www.boe.es/buscar/act.php?id=BOE-A-2015-11430 ; AEPD sobre base de legitimación del registro, https://www.aepd.es/preguntas-frecuentes/3-proteccion-de-datos-en-el-ambito-laboral/FAQ-0311-es-necesario-el-consentimiento-del-trabajador-para-implantar-un-sistema-de-control-horario ; AEPD sobre proveedores, https://www.aepd.es/preguntas-frecuentes/3-proteccion-de-datos-en-el-ambito-laboral/FAQ-0312-en-el-caso-de-que-se-trabaje-con-proveedores-como-se-establece-esa-relacion-para-el-control-horario .

## 11. API, errores, seguridad operativa y observabilidad

Contratos OpenAPI con esquemas estrictos, paginación (default 25, max 100), filtros permitidos, validación de campos y tamaños, formato de error estable (code, message, correlationId, fieldErrors sin datos sensibles); 401 no autenticado, 403 no permiso de acción, 404 recurso fuera de ámbito, 409 conflicto de estado/cupo/concurrencia, 422 validación de dominio si adoptada consistentemente, 429 rate limit. No devolver stack traces ni entidades ORM directas. DTO específicos, ignorar/rechazar campos no permitidos para evitar asignación masiva. Consultas parametrizadas, escape en UI, CSP, HSTS solo bajo HTTPS apropiado, no CORS abierto, headers de seguridad, `Cache-Control: no-store` en datos privados. Service worker cachea únicamente assets y shell, nunca API, cookies ni informes. Logs estructurados: correlationId, resultado, duración, identificadores técnicos mínimos; sin credenciales/PIN/tokens/datos sensibles. Auditoría append-only separada de logs, actor, tenant, acción, recurso, fecha, antes/después minimizados, motivo y resultado. Controlar lectura de logs por rol; métricas agregadas y health endpoints sin revelar secretos. Rate limits por identidad/dispositivo y endpoint. Protege importación CSV (tamaño, filas, encoding, esquema), rutas de archivos, SSRF sin URLs externas arbitrarias. Límite de cuerpos, timeouts, errores controlados. No depurar habilitando permisos universales.

Revisión defensiva exclusivamente del código y servicios locales propios: modelado de amenazas por frontera de confianza (navegador, BFF, IdP, quiosco, BD, ficheros, jobs, plataforma); checklist OWASP ASVS nivel 2 como objetivo, no certificación. Revisar código y bundle Angular compilado, dependencias, rutas de API visibles, source maps de release, tokens y secretos; comprobar que extraer frontend no concede acceso a datos o licencias. No almacenar reglas de autorización exclusivamente en UI; no intentar ocultar endpoints como defensa. Ejecutar escáner de dependencias, secretos, análisis estático y pruebas dinámicas locales no destructivas con herramientas gratuitas compatibles; registrar versiones, alcance, falsos positivos y bloqueos. No escanear terceros, redes corporativas ni sistemas de cliente. Cada vulnerabilidad detectada: ID, impacto, reproducción local con datos ficticios, prueba regresión, parche, resultado verificado; bloquear salida a producción ante hallazgos críticos/altos sin resolver. No afirmar seguridad absoluta.

## 12. Pueblo ficticio: dataset determinista y escenarios comerciales

10 empresas, 250 empleados sintéticos (suma comprobada): fábrica 40, cooperativa 50, almacén 35, supermercado 25, taller 20, limpieza 20, obrador 20, restaurante 15, oficina 15, comercio 10. Crear centros, equipos, roles humanos no trabajadores cuando proceda (no cuentan en 250), dispositivos, estados de plan y permisos distintos. Todas las empresas con plan y cupos coherentes (Esencial máximo 15, Profesional máximo 50, Empresa máximo 200, centros según plan). Ejemplo: fábrica Profesional, cooperativa Empresa, almacén Profesional, supermercado Profesional, taller Profesional, limpieza Empresa, obrador Profesional, restaurante Profesional, oficina Esencial, comercio Esencial. Algunas tienen periodo TRIAL o GRACE; dejar demo principal fábrica ACTIVE. Dataset reproducible con semilla y fecha de referencia configurable, IDs estables para test sin contraseñas fijas. Incluir 250 activos al arrancar (más un lote separado de históricos de bajas fuera del cupo), 40 en fábrica; añadir casos de históricos sin inflar la cifra de activos. Mezclar 60% cuenta web y quiosco, 25% solo quiosco donde proceda, 15% web (reparto objetivo, respetar capacidades de centro). Incluir jefes que son trabajadores, admin no empleado, asesoría con dos empresas, representante acotado y auditor temporal. Crear MFA de demo mediante proceso de enrolamiento o fixtures test aislados, no desactivar protección del entorno demo. Credenciales generadas localmente y archivo ignorado por Git.

Generar seis meses de eventos realistas, cuadrantes, vacaciones, bajas/recontrataciones, pausas, correcciones aprobadas/rechazadas, incidencias abiertas y notificaciones. Generar lote aparte de 4 años de histórico legal, con fechas exactamente alrededor de límites de retención y holds. No producir datos sensibles. Generación rápida por lotes, sin ejecutar millones de peticiones HTTP en seeding; seed respeta invariantes de esquema y eventos, simulación API aparte valida comportamiento real. Casos deliberadamente inválidos solo por test de API, nunca contaminar base demo. Simular una jornada de 40 operarios entrando en dos turnos, saliendo, pausando, empleado sin móvil con PIN, error de doble clic, encargado que aprueba corrección ajena, intento de consulta fuera de centro, corte de red, informe mensual, cambio de plan y recuperación. Crear guion `docs/DEMO-COMERCIAL.md` con pasos exactos y cuentas de cada perfil, sin exponer claves en documentos versionados.

## 13. Plan de aceptación obligatorio y pruebas reales

Usa JUnit 5 para dominio, integración PostgreSQL real (Testcontainers o perfil test dedicado), Playwright para E2E, k6 o JMeter local para carga. Cobertura objetivo >80% de reglas de dominio (estados, cálculos, permisos, licencia); cobertura no equivale a corrección. Tests con clock controlado, fixtures reproducibles, rollback/reset aislados. No simular RLS con H2. Contratos y frontend compilados en CI local mediante scripts, sin dependencia de GitHub Actions. Cada escenario indica esperado y observado, resultado y evidencia. Genera pruebas parametrizadas de matriz RBAC para todas las acciones, roles y alcances, tanto respuesta permitida como denegada; no limitarse a ocultar botones. Lista mínima de escenarios:

| ID | Escenario | Resultado obligatorio |
|---|---|---|
| AUTH-01 | login inválido y usuario inexistente | error genérico, rate limit, sin enumeración |
| AUTH-02 | admin sin TOTP | acceso administrativo denegado hasta MFA |
| AUTH-03 | revocar rol con sesión activa | siguiente petición denegada |
| AUTH-04 | mutación sin CSRF | rechazada |
| TEN-01 | trabajador consulta UUID ajeno | 404 sin fuga |
| TEN-02 | admin cambia tenant en petición | denegado si no pertenece |
| TEN-03 | asesoría cambia entre 2 empresas | datos correctos por contexto, sin mezclar |
| TEN-04 | pool reutiliza conexión tras error | RLS no conserva tenant anterior |
| TEN-05 | FK a centro de otra empresa | rechazada en BD |
| TEN-06 | job de informe con tenant incorrecto | no genera ni entrega datos |
| TEN-07 | consulta sin tenant | cero datos o error controlado |
| TEN-08 | responsable consulta centro histórico no autorizado | denegado |
| EMP-01 | alta válida sin email | funciona con código y quiosco |
| EMP-02 | baja con histórico | no ficha, conserva registros |
| EMP-03 | recontratación | nuevo periodo, histórico intacto |
| EMP-04 | importación con fila errónea | no persiste lote, errores claros |
| LIC-01 | alta simultánea para última plaza | una acepta, otra rechaza, cupo intacto |
| LIC-02 | CSV supera cupo | lote rechazado sin parciales |
| LIC-03 | downgrade con exceso | no nuevas altas, fichajes existentes válidos |
| LIC-04 | vencer trial y grace | transiciones temporales correctas |
| LIC-05 | restricted | ficha y exporta, premium nuevo bloqueado |
| LIC-06 | cancelar sin entrega confirmada | no cierra automáticamente |
| LIC-07 | cambio de precio | conserva versión de acuerdo anterior |
| ATT-01 | entrada válida | estado TRABAJANDO, sello servidor |
| ATT-02 | pausa y retorno | estados y minutos correctos |
| ATT-03 | salida desde pausa | cierra sin evento ficticio |
| ATT-04 | entrada doble secuencial | segunda 409 |
| ATT-05 | dos claves simultáneas | solo una transición válida |
| ATT-06 | misma clave repetida | mismo evento y respuesta |
| ATT-07 | misma clave distinta carga | 409 |
| ATT-08 | salida sin entrada | 409, opción solicitar corrección |
| ATT-09 | jornada abierta supera umbral | incidencia única, no autocierre |
| ATT-10 | turno nocturno y cambio día | total UTC correcto |
| ATT-11 | DST adelanto y retraso | 7h/9h en ejemplo definido |
| ATT-12 | jornada partida | dos sesiones, total sin duplicar |
| ATT-13 | intento de editar original | API y privilegios BD lo impiden |
| ATT-14 | cambio centro con sesión abierta | no permite segunda entrada |
| KIO-01 | PIN incorrecto repetido | bloqueo temporal individual y aviso |
| KIO-02 | empleado de otro centro | no ficha |
| KIO-03 | terminal revocado | no autentica |
| KIO-04 | finaliza fichaje | borra pantalla personal |
| OFF-01 | quiosco pierde red | muestra no registrado; no falso éxito |
| OFF-02 | declaración offline, si habilitada | pendiente, hora declarada separada |
| OFF-03 | reenvío offline | una declaración, revisión humana |
| OFF-04 | cambia usuario/tenant | cola no se atribuye a otro |
| COR-01 | empleado solicita corrección | PENDIENTE, original intacto |
| COR-02 | autoaprobación | denegada |
| COR-03 | dos aprobadores concurren | decisión única |
| COR-04 | versión efectiva obsoleta | conflicto, sin modificación parcial |
| COR-05 | corrección produce solape | rechazada |
| COR-06 | corrección aprobada | recalcula, audita y notifica |
| SCH-01 | turnos solapados | error estructural |
| SCH-02 | turno en hora DST ambigua | exige instante explícito |
| SCH-03 | publicación | visible solo versión vigente, notificación |
| SCH-04 | empleado consulta borrador | no visible |
| LEA-01 | dos solicitudes consumen último saldo | una aprueba, saldo no negativo |
| LEA-02 | ausencia aprobada | no genera evento horario |
| LEA-03 | cancelar aprobada | reversión auditada |
| LEA-04 | planificador consulta motivo | no recibe motivo sensible |
| REP-01 | PDF/CSV/XLSX de mismo rango | totales consistentes |
| REP-02 | fórmula maliciosa en nombre sintético | exportación no ejecuta fórmula |
| REP-03 | permiso revocado después de crear job | no descarga |
| REP-04 | archivo expirado o ruta alterada | denegado |
| REP-05 | trabajador descarga propio en plan restringido | permitido |
| SUP-01 | soporte sin autorización | sin acceso laboral |
| SUP-02 | grant caducado o revocado | acceso denegado |
| SUP-03 | soporte intenta editar | denegado, auditable |
| PRIV-01 | borrado durante retención legal | bloqueado |
| PRIV-02 | retención hold | preserva dato |
| PRIV-03 | cierre empresa | exportación completa y entrega verificada |
| UI-01 | navegación trabajador móvil/teclado | accesible, acciones válidas |
| UI-02 | sesión expirada durante fichaje | no muestra éxito, recuperación segura |
| UI-03 | PWA logout | no cache de API ni datos sensibles |
| OPS-01 | backup restaurado en entorno distinto | recuentos, hashes, acceso y permisos correctos |
| OPS-02 | reinicio durante outbox/job | reintento sin duplicado |

Carga: 10 VU smoke; 50 VU 15 min operativa mixta; 200 VU simultáneos durante 60 s con 250 identidades distintas repartidas entre empresas, acciones válidas según estado inicial; caso separado de carrera mismo empleado. Si hardware no soporta 200 VU, ejecutar máximo seguro, marcar objetivo NO VERIFICADO y registrar CPU/RAM/disco/versión. Métricas p50/p95/p99, tasa errores inesperados, throughput, conexiones, duplicados y fugas. Objetivo local p95 <1s fichaje online y <2s consultas paginadas, sin errores inesperados ni duplicados, cero fugas; no prometer SLA producción. Distinguir respuestas 409 esperadas en escenarios de carrera de fallos inesperados. No usar usuarios reales. Backup: PostgreSQL + datos de IdP + volúmenes privados necesarios + configuración sin secretos en claro, restauración en instancia test aislada con verificación de recuentos, registros, permisos, sesión/reautenticación y checksums. Objetivo cero pérdida respecto al instante de backup consistente, no prometer RPO cero entre backups. Documentar RPO/RTO medidos, procedimiento y limitaciones.

## 14. Fases y puertas de calidad

Fase 1 auditoría, memoria compacta, ER, matriz RBAC, contratos API iniciales y decisiones. Fase 2 esqueleto, identidad BFF, RLS, migraciones, UI base, scripts y test aislamiento. Fase 3 plataforma, empresas, licencias y personal, invitaciones, roles, cupos, demo mínima. Fase 4 núcleo fichaje online, quiosco, correcciones, incidencias, cálculo e informes legales básicos; esta es la primera demo comercial útil. Fase 5 turnos, vacaciones, bolsa, informes ampliados, notificaciones; Fase 6 funcionalidades secundarias (soporte, landing privada, exportaciones avanzadas, offline declarado si viable), accesibilidad y experiencia. Fase 7 dataset pueblo, E2E, carga, auditoría defensiva y restauración. Fase 8 documentación, revisión final, demo y checklist producción. Implementa seguridad desde fase 2 y no la aplaces hasta fase 7. Las fases posteriores no rompen flujos previos. Cada fase: compilar, ejecutar tests afectados y suite regresión, revisar hallazgos, actualizar docs. Si falta herramienta, resuelve alternativa compatible sin instalar globalmente o informa bloqueo. No saltes fases afirmando terminadas. No dejes botones decorativos; funcionalidad pendiente deshabilitada y etiquetada, o fuera de menú hasta estar lista. Prioridad: fichaje, permisos, integridad, exportación y experiencia básica antes de módulos premium. No dediques horas a animaciones antes de cerrar dominio.

## 15. Entrega y preparación de producción

Entregar código local, `README`, `docs/ARQUITECTURA.md`, `docs/PERMISOS.md` con catálogo y matriz exacta, `docs/DOMINIO.md` (estados/ejemplos), `docs/DEMO-COMERCIAL.md`, manual trabajador/quiosco/admin/plataforma, `docs/SEGURIDAD.md`, `docs/PRIVACIDAD.md`, `docs/PRODUCCION.md`, `docs/EVIDENCIAS.md`, SBOM/inventario licencias y scripts de arranque, test, backup/restore. Manuales con pasos que realmente funcionan. El perfil prod-local no es producción autorizada. Checklist futuro: titularidad y licencia del código, compatibilidad con obligaciones laborales de la propietaria, contrato comercial y encargo, revisión normativa y jurídica, proveedores y transferencias, dominio/TLS, hosting con capacidad y coste presupuestado, copias cifradas y recuperación, rotación de secretos, actualizaciones, monitorización, política de incidentes, soporte, accesibilidad, pruebas independientes, continuidad si falla Internet y exportación al abandonar. No activar ningún servicio de pago. Coste de desarrollo local no equivale a operar SaaS gratuitamente.

Informe al cerrar sesión o fase: estado TERMINADO/PARCIAL/PENDIENTE/BLOQUEADO por fase; archivos cambiados; comandos y URLs locales reales; cómo generar credenciales demo y MFA sin publicar secretos; pruebas ejecutadas con resultados exactos y evidencia (NO VERIFICADO si faltan); vulnerabilidades corregidas y riesgos restantes; rendimiento y restauración medidos; decisiones y pendientes jurídicos; próximo paso único reproducible; Git status y confirmación de no commit/push/publicación. No declares lista para vender a clientes reales si faltan revisión, infraestructura o aceptación. No prometas ausencia total de errores. Si agotas contexto, actualiza docs/ESTADO.md y deja instrucciones para retomar sin reenviar este prompt.

## 16. Orden de inicio

Comienza ahora por inspeccionar el directorio y herramientas. Si es seguro, escribe CLAUDE.md compacto y estado inicial. Después implementa fase 1 y avanza secuencialmente con pruebas. Evita preguntas que ya están contestadas en este documento. Solo pide intervención para autorización de cambios globales, gastos, exposición externa, operaciones destructivas fuera de demo/test, incompatibilidad material o decisiones legales/comerciales no resolubles con defaults reversibles. No solicites confirmación entre fases locales seguras. No contactes empresas ni envíes correos reales. Toda ejecución y evidencia deben corresponder al entorno disponible.
