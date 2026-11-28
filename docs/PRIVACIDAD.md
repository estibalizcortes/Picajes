# Privacidad y cumplimiento (BORRADOR, no asesoramiento juridico)

Este documento es un borrador tecnico para que la propietaria y su asesoria lo revisen.
**No es asesoramiento juridico** y no se debe entregar a un cliente como tal. Nada aqui
certifica cumplimiento.

## Reparto de responsabilidades (a confirmar en contrato)
- La **empresa cliente** es normalmente responsable del tratamiento de los datos laborales
  de su plantilla.
- La **proveedora del SaaS** actua como encargada del tratamiento, con contrato conforme al
  art. 28 RGPD.
- Los **datos comerciales propios** de la proveedora (leads, facturacion, contacto) se
  determinan por separado: ahi la proveedora es responsable.

## Inventario de datos (lo que el modelo guarda hoy)
| Dato | Tabla | Finalidad | Minimizacion aplicada |
|---|---|---|---|
| Nombre visible, codigo de empleado | `employee` | identificar el registro de jornada | sin DNI/NIE, sin direccion, sin telefono |
| Username, email opcional | `identity` | autenticacion y recuperacion | el email es opcional; sin email no se impide trabajar |
| Hash de PIN | `employee_pin` | identificacion en quiosco | solo hash Argon2id; nunca el PIN en claro, nunca se muestra el anterior |
| Recuento de intentos | `punch_attempt` | limitar fuerza bruta | se guarda el resultado, nunca el PIN introducido |
| Eventos de fichaje | `punch_event` | obligacion de registro de jornada | hora, accion, centro, canal. Sin GPS, sin foto, sin biometria |
| Periodos de empleo y condiciones | `employment_period`, `contract_schedule_version` | calcular previstas vs efectivas | sin salario, sin categoria profesional |
| Ausencias | `leave_request` | organizar el trabajo | categorias sin diagnostico; el campo de nota avisa de no incluir informacion medica |
| Saldos | `leave_balance_entry` | derechos de vacaciones | libro mayor con motivo en ajustes |
| Auditoria | `audit_event` | trazabilidad de decisiones | antes/despues minimizados |

**Lo que deliberadamente NO se guarda:** DNI/NIE, IBAN, diagnosticos, partes medicos,
justificantes, GPS continuo, fotografias, capturas de pantalla, pulsaciones de teclado y
cualquier puntuacion de productividad.

## Retencion
- Registros de jornada: **al menos 4 años** desde la fecha del registro, conforme al
  art. 34.9 ET, y conservacion adicional solo por obligacion o bloqueo legal documentado
  (`retention_hold`).
- Otros datos: plazo proporcional y configurable bajo instrucciones del responsable.
- Una solicitud de supresion **no** elimina automaticamente registros sujetos a obligacion
  legal: se gestiona, se documenta la decision y se informa a la persona.
- La baja de un empleado **no** elimina sus registros; finaliza el periodo de empleo e
  inhabilita las credenciales de fichaje.
- No existe endpoint de borrado masivo. La purga es una operacion privilegiada con
  aprobacion, listado previo, auditoria y control de bloqueos legales.

## Derechos de las personas
Acceso al propio registro historico siempre disponible: por cuenta de consulta si esta
habilitada, o mediante entrega verificada por la empresa. **No se condiciona a contratar
un plan superior**: la empresa puede exportar y facilitar los registros en cualquier
estado de suscripcion.

## Correo y servicios externos
En dev/test/demo el correo va exclusivamente a Mailpit local con dominios `.test`. No se
envia ningun correo real ni se transmite dato alguno a servicios externos. En produccion
futura el adaptador SMTP sera aprobado y la configuracion por defecto no enviara nada.

## Pendiente de redactar y revisar juridicamente
- Aviso informativo a la plantilla.
- Contrato de encargo del tratamiento (art. 28 RGPD) y lista de subencargados.
- Procedimiento de incidentes de seguridad: deteccion, alcance, contencion, notificacion
  al cliente sin demora indebida y revision de obligaciones de comunicacion.
- Procedimiento de salida y devolucion/borrado al terminar el contrato.
- Evaluacion de impacto, si la asesoria la considera necesaria.
- Verificacion de la normativa vigente aplicable y de las reglas sectoriales (tiempo
  parcial, horas extraordinarias, conductores, agricultura) **antes** de produccion.

## Referencias a contrastar antes de produccion
- Estatuto de los Trabajadores: https://www.boe.es/buscar/act.php?id=BOE-A-2015-11430
- AEPD, base de legitimacion del control horario:
  https://www.aepd.es/preguntas-frecuentes/3-proteccion-de-datos-en-el-ambito-laboral/FAQ-0311-es-necesario-el-consentimiento-del-trabajador-para-implantar-un-sistema-de-control-horario
- AEPD, relacion con proveedores:
  https://www.aepd.es/preguntas-frecuentes/3-proteccion-de-datos-en-el-ambito-laboral/FAQ-0312-en-el-caso-de-que-se-trabaje-con-proveedores-como-se-establece-esa-relacion-para-el-control-horario

No se afirma que el art. 34.9 ET exija literalmente registrar cada pausa: las pausas se
registran porque son necesarias para un calculo fiable del tiempo efectivo segun la
politica de la empresa. Esa interpretacion la debe validar la asesoria.
