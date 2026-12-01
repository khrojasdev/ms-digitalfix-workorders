# ms-digitalfix-workorders

**Proyecto:** DigitalFix - Gestion de ordenes de trabajo para una red de 20 empresas de mantenimiento electrico  
**Componente:** Microservicio  
**Asignatura:** DSY1107 Desarrollo Cloud Native I - Duoc UC  
**Primera entrega (EP1):** 14 de septiembre de 2026

## Descripcion

Gestion de ordenes de trabajo: creacion, maquina de estados, asignacion y trazabilidad.

## Tecnologias

Spring Boot 3, Spring Data JPA, Oracle, Flyway, RabbitMQ, Kafka

## API

Todas las rutas llegan por el BFF, que agrega la empresa, el usuario y los roles.

| Metodo | Ruta | Quien | Que hace |
|---|---|---|---|
| POST | `/api/workorders` | ADMIN, SUPERVISOR, CLIENTE | Crea la orden (queda CREADA) |
| GET | `/api/workorders?status=&from=&to=` | todos menos TECNICO | Lista con filtros opcionales; el CLIENTE ve solo las suyas |
| GET | `/api/workorders/{id}` | segun rol | Detalle con su historial (CLIENTE: las suyas; TECNICO: las asignadas) |
| GET | `/api/workorders/mias` | TECNICO | Su ficha y sus ordenes asignadas |
| PUT | `/api/workorders/{id}/status` | ADMIN, SUPERVISOR, TECNICO, CLIENTE (solo cancelar) | `{"status": "...", "comentario": "opcional", "version": 4}`; el `comentario` es obligatorio si el TECNICO cancela |
| PUT | `/api/workorders/{id}/asignacion` | ADMIN, SUPERVISOR | `{"tecnicoId": 3, "comentario": "opcional", "version": 4}`; tambien reasigna |
| PUT | `/api/workorders/{id}/liberacion` | TECNICO a cargo, ADMIN, SUPERVISOR | `{"motivo": "Se averio la camioneta"}`; la orden queda POR_REASIGNAR |
| GET/POST/PUT/DELETE | `/api/workorders/tecnicos` | ADMIN, SUPERVISOR | Tecnicos de terreno |

Ciclo de la orden: `CREADA -> ASIGNADA -> EN_DESPLAZAMIENTO -> EN_EJECUCION -> CERRADA`,
con `CANCELADA` desde cualquier estado que no sea final (CREADA, ASIGNADA,
EN_DESPLAZAMIENTO, EN_EJECUCION o POR_REASIGNAR). Un cambio no
permitido responde 409 (por ejemplo "No se puede pasar a EN_EJECUCION sin ASIGNAR un tecnico").

### Casos borde

- **El tecnico no puede seguir** (falla del vehiculo, salud, falta un repuesto). Desde
  ASIGNADA, EN_DESPLAZAMIENTO o EN_EJECUCION libera la orden con un motivo obligatorio.
  Queda `POR_REASIGNAR`, sin tecnico, con "Liberada por <nombre>: <motivo>" en el
  historial. Sale de sus ordenes y deja de poder tocarla. A POR_REASIGNAR no se llega
  con un cambio de estado suelto: solo por `/liberacion`.
- **Emergencia en terreno.** Si la orden ya no se puede hacer (accidente, el lugar
  no es seguro, el cliente no esta), el tecnico a cargo la cancela desde ASIGNADA,
  EN_DESPLAZAMIENTO o EN_EJECUCION mandando `comentario` con el motivo; sin motivo
  responde 400. Se avisa al cliente, queda en la auditoria y el stock reservado
  vuelve al catalogo. Si el trabajo si se puede hacer pero no por el, lo correcto
  es liberar la orden, no cancelarla.
- **Reasignar en transito.** El supervisor puede asignar otro tecnico con la orden
  ASIGNADA, EN_DESPLAZAMIENTO o POR_REASIGNAR. La orden vuelve a ASIGNADA y el
  historial dice "Reasignada a X (antes: Y)". Con la orden EN_EJECUCION hay que
  liberarla primero, para que el motivo quede registrado.
- **El cliente cancela.** Solo su propia orden y solo mientras nadie va en camino
  (CREADA, ASIGNADA o POR_REASIGNAR). Con el tecnico en ruta responde 409 y le pide
  hablar con el supervisor. La cancelacion viaja como evento y catalog devuelve el
  stock que se habia descontado al asignar.
- **Dos personas cambian la misma orden.** Cada orden tiene `version` (`@Version` de
  JPA). Si el cambio trae la version que vio quien lo hace y la orden ya cambio,
  responde 409 `CONFLICTO`. Si dos escrituras chocan en la base, la segunda responde
  409 `MODIFICADA_POR_OTRO`. En ningun caso se pisa el cambio del otro.
- **Desactivar un tecnico con trabajo a cargo.** Responde 409 con el numero de las
  ordenes activas; primero hay que reasignarlas o liberarlas.

Cada paso queda en `historial_orden` con quien lo hizo y el comentario, si lo hubo.

El tecnico no se da de alta dos veces: cuando entra por primera vez con el rol
TECNICO del tenant, se vincula con la ficha que tenga su mismo correo o, si no
existe, se le crea una con el nombre y el correo de su cuenta.

## Mensajeria (RabbitMQ)

Productor. Cada cambio se publica en `ordenes.negocio.exchange` (topic) con la
routing key `ordenes.eventos.<tipo>`, por ejemplo `ordenes.eventos.asignada`.
Nombres en `application.yml` (`amqp.*`) y exchange declarado en `config/RabbitMQConfig`.

| Consumidor | Cola | Para que |
|---|---|---|
| ms-digitalfix-audit | `ordenes.auditoria.queue` | Bitacora |
| ms-digitalfix-report | `ordenes.reportes.queue` | Indicadores |
| ms-digitalfix-notify | `ordenes.avisos.queue` | Avisos al cliente y ticket de despacho |
| ms-digitalfix-catalog | `catalogo.stock.ordenes.queue` | Descuento de stock al asignar |

El evento lleva `eventKey` (idempotencia), `correlacionId` (si la peticion no trae
uno se usa la propia clave), estado anterior y nuevo, servicio, tecnico y la nota
del cambio.

## Streaming (Kafka)

Ademas de RabbitMQ, cada hecho de la orden se publica en el topico
`digitalfix.ordenes.actividad` (3 particiones, 3 replicas, `cleanup.policy=delete`,
retencion de 7 dias, `min.insync.replicas=2`). RabbitMQ reparte tareas que se hacen
una vez (auditar, descontar stock, avisar); Kafka guarda el flujo de hechos para que
varios consumidores lo lean en tiempo real o lo vuelvan a leer desde el inicio.

- Clave del mensaje = id de la orden: todos los eventos de una orden caen en la misma
  particion y se leen en orden.
- Productor confiable: `acks=all`, `enable.idempotence=true`, compresion lz4.
- Se publica despues del commit (`DespuesDelCommit`): un rollback no deja eventos
  de cambios que no existieron.
- Si Kafka no responde, la orden igual se guarda (espera maxima de 5 s) y el error
  queda en el log con la orden y el tipo de evento.
- El topico se declara en `config/KafkaConfig` con los parametros de `digitalfix.kafka`
  en `application.yml`; el mismo topico lo crea el script de digitalfix-infra.
- `KAFKA_HABILITADO=false` lo apaga (pruebas y desarrollo sin brokers).

Lo consumen ms-digitalfix-report (metricas en vivo y alertas de SLA) y el BFF
(panel en vivo por SSE).

## Integrantes

| Integrante | GitHub |
|---|---|
| Kevin Rojas | @khrojasdev |
| Christopher Perez | @ChrisPerezV |
| Diego Lopez | @DiegoLopez-f |

## Repositorios del proyecto

- [`digitalfix-frontend`](https://github.com/khrojasdev/digitalfix-frontend) - Frontend
- [`ms-digitalfix-bff`](https://github.com/khrojasdev/ms-digitalfix-bff) - BFF / API interna
- [`ms-digitalfix-usuarios`](https://github.com/khrojasdev/ms-digitalfix-usuarios) - Microservicio
- [`ms-digitalfix-catalog`](https://github.com/khrojasdev/ms-digitalfix-catalog) - Microservicio
- [`ms-digitalfix-workorders`](https://github.com/khrojasdev/ms-digitalfix-workorders) - Microservicio **(este)**
- [`ms-digitalfix-notify`](https://github.com/khrojasdev/ms-digitalfix-notify) - Microservicio
- [`ms-digitalfix-report`](https://github.com/khrojasdev/ms-digitalfix-report) - Microservicio
- [`ms-digitalfix-audit`](https://github.com/khrojasdev/ms-digitalfix-audit) - Microservicio
- [`digitalfix-infra`](https://github.com/khrojasdev/digitalfix-infra) - Infraestructura


## Tablero

El backlog completo vive en un unico GitHub Project que enlaza los ocho repositorios.
Columnas: Backlog, To Do, In Progress, In Review, Done. Limite de trabajo en curso: 2 tarjetas por persona.

## Como se trabaja aqui

1. Cada tarea del tablero tiene su propia rama, indicada en el cuerpo del issue.
2. `git switch <rama>` - nunca se trabaja directamente sobre `main`.
3. Commits con Conventional Commits: `feat(catalogo): agrega endpoint de servicios`.
4. Pull request hacia `main` con `Closes #<numero del issue>` en la descripcion.
5. Revisa un companero distinto del autor. Recien ahi se hace merge.

Referencias entre repositorios: `khrojasdev/otro-repo#12`.

## Configuracion

Ninguna credencial vive en este repositorio. Todo llega por variables de entorno;
revisa `.env.example` para saber cuales.
