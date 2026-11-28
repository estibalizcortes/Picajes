# Inventario de licencias (backend)

Generado con `./mvnw license:add-third-party`; el detalle completo esta en
`backend/target/licenses/THIRD-PARTY.txt` (288 dependencias, no versionado porque es un
artefacto de build). Fecha de generacion: 2026-11-28.

## Resumen
| Licencia | Dependencias | Valoracion para uso comercial |
|---|---|---|
| Apache-2.0 (todas sus variantes de texto) | 245 | permisiva, sin obligaciones relevantes mas que atribucion |
| Eclipse Public License 2.0 / 1.0 | 17 | copyleft debil a nivel de fichero; no afecta a codigo propio que solo la usa como biblioteca |
| BSD 2/3-Clause | 8 | permisiva |
| Universal Permissive License 1.0 | 2 | permisiva |
| MIT / MIT-0 | 2 | permisiva |
| Public Domain | 2 | sin obligaciones |
| Eclipse Distribution License 1.0 (BSD) | 2 | permisiva |

## Requieren revision juridica expresa (no son bloqueos, son avisos)
Todas las entradas con mencion de GPL son **dual-licencia con excepcion de Classpath**, el
patron habitual de Jakarta EE y OpenJDK. La excepcion permite enlazar sin que el copyleft
se propague al codigo propio, pero conviene que la asesoria lo confirme por escrito:

- `io.smallrye.classfile:jdk-classfile-backport:26` — GPL-2.0 **con** Classpath Exception
  (unica dependencia sin alternativa permisiva en la pareja).
- `jakarta.el:jakarta.el-api:6.0.1` — EPL-2.0 **o** GPL-2.0 con Classpath Exception.
- `jakarta.json:jakarta.json-api:2.1.3` — EPL-2.0 **o** GPL-2.0 con Classpath Exception.
- `org.eclipse.parsson:parsson:1.1.9` — EPL-2.0 **o** GPL-2.0 con Classpath Exception.
- `org.glassfish.expressly:expressly:6.0.0` — EPL-2.0 **o** GPL-2.0 con Classpath Exception.
- `javax.annotation:javax.annotation-api:1.3.2` — CDDL + GPL-2.0 con Classpath Exception.

## Software de infraestructura
| Componente | Licencia | Nota |
|---|---|---|
| PostgreSQL 16 | PostgreSQL License | permisiva; apta para uso comercial |
| Flyway (community) | Apache-2.0 | las ediciones de pago no se usan |
| Quarkus | Apache-2.0 | |
| Keycloak | Apache-2.0 | **no instalado**: requiere aprobacion (D-003) |
| Mailpit | MIT | solo dev/test/demo |
| Imagenes Docker `postgres:16-alpine`, `axllent/mailpit` | licencias de los componentes incluidos | revisar las dependencias transitivas de la imagen antes de produccion |
| **Docker Desktop** | licencia comercial segun tamaño de empresa | **no se presume gratuito**. Alternativas a evaluar: Podman (Apache-2.0), Rancher Desktop (Apache-2.0), Docker CE sobre WSL2 |

## Lo que falta
- SBOM formal (CycloneDX o SPDX): **PENDIENTE**. Se puede generar con el plugin
  `cyclonedx-maven-plugin`, que todavia no esta añadido.
- Inventario de licencias del frontend: **PENDIENTE** (no hay frontend aun).
- Escaneo de vulnerabilidades conocidas (CVE) de las dependencias: **PENDIENTE**.
