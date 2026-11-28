# Pendientes

## Bloqueos que requieren decision humana
| # | Asunto | Que hace falta |
|---|---|---|
| B-1 | **Proveedor OIDC** | Aprobar e instalar Keycloak u otra alternativa evaluada en D-003. Sin esto no hay login, ni UI, ni quiosco, ni E2E. No se implementa un login propio: la especificacion lo prohibe |
| B-2 | **Runtime de contenedores** | Este entorno no tiene daemon Docker. En la maquina Windows hay que elegir un runtime con licencia valida para la empresa: Docker Desktop **no se presume gratuito**. Alternativas: Podman, Rancher Desktop, Docker CE sobre WSL2 |
| B-3 | **Herramientas de carga** | k6 o JMeter no estan instalados y no se instala nada global sin permiso |
| ~~B-4~~ | ~~Confirmar el trabajo en Git~~ | **RESUELTO 2026-11-28**: commit `c480f12` publicado en `origin/claude/new-session-jlaack` |
| B-5 | **Revision juridica** | Aviso informativo, contrato de encargo art. 28, retencion, reglas sectoriales. Los borradores de `PRIVACIDAD.md` no son asesoramiento |
| B-6 | **Licencias con mencion de GPL** | 6 dependencias dual-licencia con excepcion de Classpath. Confirmacion por escrito de la asesoria (ver `LICENCIAS.md`) |

## Deuda tecnica consciente
| # | Asunto | Por que se dejo asi |
|---|---|---|
| D-1 | `work_session_projection` no se escribe todavia | el calculo se hace en memoria desde los eventos; la proyeccion es cache y se añadira cuando haya consultas que la necesiten |
| D-2 | Sin JaCoCo | la cobertura sin modulos implementados daria un numero engañoso |
| D-3 | Sin SBOM formal | falta añadir `cyclonedx-maven-plugin` |
| D-4 | `report_job.requested_by` con FK diferida a `membership` | evita problemas de orden de insercion; conviene revisarlo al implementar informes |
| D-5 | Scripts `.ps1` sin ejecutar | no hay PowerShell aqui; hay que probarlos en Windows antes de confiar en ellos |
| D-6 | Sin pruebas HTTP del recurso REST | el recurso existe pero sin identidad no se puede autenticar una peticion; la logica si esta probada a nivel de servicio |

## Funcionalidad no implementada (esquema listo, logica ausente)
Quiosco y PIN · correcciones · incidencias · cuadrantes · ausencias y saldos ·
informes y exportaciones · notificaciones y outbox · soporte y accesos temporales ·
licencias y cupos · plataforma y facturacion · landing privada · dataset del pueblo
ficticio · offline declarado · frontend completo.

## Riesgos abiertos
1. **Sin autenticacion no hay producto utilizable.** Lo construido es solido pero no se
   puede demostrar a un cliente todavia.
2. **Nada de esto es produccion.** El perfil `prod-local` valida configuracion; no es un
   despliegue autorizado.
3. **No se ha buscado vulnerabilidades.** No se afirma su ausencia.
4. **El rendimiento no se ha medido.** Los objetivos de latencia (p95 < 1 s en fichaje)
   estan **NO VERIFICADOS**.
