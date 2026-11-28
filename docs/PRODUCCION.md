# Preparacion de produccion (checklist, no autorizacion)

El perfil `prod-local` **no es produccion**: valida configuracion en la maquina local sin
exponer nada a Internet. Este documento es la lista de lo que haria falta, no una
declaracion de que el producto este listo. Hoy **no lo esta**.

## Bloqueantes absolutos antes de cualquier cliente real
1. Autenticacion funcionando con un proveedor OIDC aprobado, MFA TOTP para los roles
   administrativos y revocacion inmediata en servidor.
2. Interfaz de usuario (no existe).
3. Modulos de licencias, correcciones, informes y quiosco (no existen).
4. Revision juridica completa: aviso informativo, contrato de encargo art. 28, retencion,
   reglas sectoriales aplicables.
5. Revision de seguridad con escaneres ejecutados y hallazgos criticos y altos resueltos.
6. Pruebas E2E y de carga ejecutadas con resultados registrados.
7. Procedimiento de copia y restauracion probado en un entorno distinto, con RPO y RTO
   medidos.

## Checklist de la propietaria
- [ ] Titularidad y licencia del codigo propio.
- [ ] Contrato comercial y contrato de encargo del tratamiento.
- [ ] Confirmacion escrita de la asesoria sobre las 6 dependencias dual-licencia GPL con
      excepcion de Classpath (`LICENCIAS.md`).
- [ ] Licencia del runtime de contenedores apta para el tamaño de la empresa.
- [ ] Dominio y TLS; HSTS solo cuando HTTPS este correctamente configurado.
- [ ] Hosting con capacidad y coste presupuestado. **El coste de desarrollo local no
      equivale a operar un SaaS.**
- [ ] Copias cifradas, probadas y con recuperacion verificada.
- [ ] Rotacion de secretos y procedimiento de actualizacion de dependencias.
- [ ] Monitorizacion y politica de incidentes.
- [ ] Soporte: horario real comprometido. **No vender 24/7 sin equipo.**
- [ ] Auditoria de accesibilidad WCAG 2.2 AA por un tercero.
- [ ] Pruebas independientes de seguridad.
- [ ] Continuidad si falla Internet: procedimiento de contingencia manual del quiosco.
- [ ] Procedimiento de salida y exportacion completa al terminar el contrato.

## Lo que no se puede prometer
Disponibilidad 24/7, cumplimiento certificado, ausencia de vulnerabilidades, SLA de
produccion y firma electronica cualificada. Nada de eso esta verificado ni implementado.
