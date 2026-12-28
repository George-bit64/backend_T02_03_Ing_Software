# SGRH: Sistema de Gestión de Reservas de Hoteles

API REST para la gestión de reservas de un hotel de hasta 80 habitaciones: configuración, clientes, habitaciones y reservas, facturación y pagos, ingresos y egresos, y reportes. El alcance es **solo backend**: no incluye interfaz web.

## Stack

| Pieza | Tecnología |
|---|---|
| Lenguaje | Java 21 |
| Framework | Spring Boot 4.2.1 |
| Base de datos | PostgreSQL 16 |
| Migraciones | Flyway |
| Seguridad | Spring Security con JWT (HS256) y contraseñas con BCrypt |
| Documentación | springdoc-openapi (Swagger UI) |
| Exportación | Apache POI (Excel) y OpenPDF (PDF) |
| Pruebas | JUnit 5, Mockito y Testcontainers (PostgreSQL) |

## Arquitectura

Paquete base `ec.edu.ups.sgrh`, organizado por capas:

| Paquete | Contenido |
|---|---|
| `model` | Entidades JPA y enumeraciones |
| `repository` | Interfaces Spring Data JPA |
| `service` | Interfaces `XService` e implementaciones `XServiceImpl` con las reglas de negocio y las transacciones |
| `controller` | Controladores REST: solo HTTP y documentación OpenAPI |
| `response` | Envoltorio de respuesta `ResponseRest` y DTO de salida |

Paquetes de apoyo: `request` (DTO de entrada con Bean Validation), `exception` (excepciones de negocio y manejo global de errores), `config` (seguridad, JWT, OpenAPI y reloj) e `integration` (adaptadores externos).

Flujo de una petición:

```
controller → service → repository → PostgreSQL
```

Los controllers nunca acceden a `repository` ni devuelven entidades JPA.

### Formato de respuesta

Todas las respuestas, también las de error, usan `ResponseRest` (salvo los [reportes exportados](#exportar-reportes)), con dos listas que nunca son nulas: `data` y `errors`.

Éxito (`200 OK`):

```json
{
  "data": [
    { "id": "3f1c2a8e-5b7d-4c1e-9a2b-1d2e3f4a5b6c", "usuario": "mlopez", "perfil": "RECEPCIONISTA", "activo": true }
  ],
  "errors": []
}
```

Error de validación (`400 Bad Request`, un error por campo):

```json
{
  "data": [],
  "errors": [
    { "codigo": 400, "mensaje": "La contraseña debe tener entre 8 y 72 caracteres", "campo": "clave" }
  ]
}
```

Sin autenticación o sin permiso (`401` / `403`), el mensaje es siempre `"Acceso no autorizado"`, con `"campo": null`. Los errores nunca incluyen trazas, SQL ni nombres de restricciones de la base de datos.

## Estado actual

### Funcionalidades

- **Base:** estructura por capas, `ResponseRest`/`ErrorRest`, manejo global de errores, seguridad y OpenAPI.
- **Usuarios y parámetros:** login con JWT, gestión de usuarios con bloqueo tras 5 intentos fallidos, parámetros del hotel versionados y bitácora de operaciones (RF-01, RF-02, RF-04).
- **Cuentas y reglas contables:** plan de cuentas jerárquico y reglas que definen las cuentas del debe y del haber por operación (RF-03).
- **Clientes:** registro con validación de cédula y RUC, búsqueda, edición, consentimiento y solicitudes sobre datos personales (RF-05, RF-06, RF-08).
- **Historial del cliente:** todas sus reservas, con su valor facturado y los totales (RF-07).
- **Habitaciones:** tipos de habitación, habitaciones con su mantenimiento y tarifas por temporada (RF-09).
- **Disponibilidad y reservas:** habitaciones libres con su precio por noche, creación y consulta de reservas, y protección contra la sobre-reserva (RF-10, RF-11, RF-12).
- **Pagos:** anticipos y pagos parciales o totales, cada uno con su ingreso y su asiento contable, y confirmación automática de la reserva (RF-21, RF-23, RF-25).
- **Ciclo de la reserva:** modificación, cancelación con penalidad, check-in con registro de huéspedes, check-out y limpieza de habitaciones (RF-14, RF-15, RF-17, RF-18).
- **No-show:** marca automática de las reservas confirmadas sin check-in y liberación de sus habitaciones (RF-16).
- **Correo de confirmación:** envío automático al cliente cuando su reserva se confirma, con reintentos y reenvío manual (RF-13); ver [Correo de confirmación](#correo-de-confirmación).
- **Facturación:** emisión de facturas con cálculo de IVA, numeración consecutiva, envío y reintentos (RF-20 y RF-19 en parte). **El SRI es simulado**; ver [Facturación: SRI simulado](#facturación-sri-simulado).
- **Anulación de facturas:** mediante una nota de crédito autorizada por el SRI simulado (RF-22); ver [Anular una factura](#anular-una-factura).
- **Gastos:** registro y consulta de gastos operativos, cada uno con su asiento contable (RF-24, RF-25).
- **Reportes:** libro diario, registro de huéspedes y registro de ocupación diario o mensual (RF-26, RF-27, RF-28).
- **Exportación de reportes:** los tres reportes en PDF y Excel (RF-29); ver [Exportar reportes](#exportar-reportes).

### Limitaciones conocidas

- **Facturación electrónica (RF-19, en parte):** el SRI es simulado. Faltan la conexión real, el XML según su ficha técnica, la firma con certificado y el RIDE impreso y enviado por correo.
- **Anulación de facturas:** no genera asiento ni devolución, y el ingreso no se revierte.
- **Pagos:** no se editan ni se eliminan, y no hay devoluciones. La penalidad de una cancelación se registra, pero no genera asiento.
- **Saldo autorizado en el check-out:** no se puede cobrar después.
- **Reservas PENDIENTE:** no vencen; se cancelan a mano.
- **Solicitudes de eliminación de datos:** se registran, pero no borran ni anonimizan al cliente.
- **Ocupación:** usa el total actual de habitaciones, también para fechas pasadas, y no descuenta las que están en mantenimiento.
- **Rendimiento:** no se hizo una prueba de carga con usuarios simultáneos (RNF-01).

## Cómo ejecutar

### Requisitos

- JDK 21
- Docker, para PostgreSQL y para las pruebas de integración

### 1. Levantar PostgreSQL

```bash
docker run -d --name sgrh-db -p 5432:5432 \
  -e POSTGRES_DB=sgrh -e POSTGRES_USER=sgrh -e POSTGRES_PASSWORD=sgrh \
  postgres:16
```

Flyway crea el esquema al arrancar la aplicación.

### 2. Variables de entorno obligatorias

Los valores son de ejemplo; usa los tuyos.

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/sgrh
export SPRING_DATASOURCE_USERNAME=sgrh
export SPRING_DATASOURCE_PASSWORD=sgrh

# Clave de firma del JWT: 32 caracteres o más. La aplicación no arranca sin ella.
export SGRH_JWT_SECRET="$(openssl rand -base64 48)"

# Hash BCrypt de la clave inicial del usuario "admin" (nunca la clave en texto plano).
# Ejemplo con htpasswd (paquete apache2-utils o httpd-tools):
export SGRH_ADMIN_CLAVE_HASH="$(htpasswd -bnBC 10 "" 'CambiaEstaClave2026' | tr -d ':\n')"
```

Después del primer ingreso, actualiza la cédula y el correo del usuario `admin`, que se crean con valores provisionales.

### 3. Ejecutar y probar

```bash
./mvnw spring-boot:run   # inicia la API en http://localhost:8080
./mvnw test              # pruebas; las de integración necesitan Docker en ejecución
```

## Facturación: SRI simulado

La aplicación **no se conecta al SRI**. El XML, su firma y el número de autorización (`SIMULADO-...`) son simulados, así lo indican, y **las facturas no tienen validez tributaria**. Por eso RF-19 se cumple solo en parte: su criterio de aceptación exige la autorización en el ambiente de pruebas del SRI y el RIDE impreso y enviado por correo.

La variable opcional `SGRH_SRI_SIMULADO` elige la respuesta del simulador; se lee al arrancar:

| Valor | Resultado de la factura |
|---|---|
| `AUTORIZA` (por defecto) | `AUTORIZADA`, con su número |
| `RECHAZA` | `RECHAZADA`, con el motivo en la respuesta |
| `NO_RESPONDE` | `PENDIENTE_ENVIO`; se reintenta cada 10 minutos y, tras 144 intentos (24 horas), pasa a `ERROR_ENVIO` |

### Anular una factura

Una factura `AUTORIZADA` no se edita ni se elimina: solo se anula con una nota de crédito por su valor total.

```json
POST /api/v1/facturas/{id}/nota-credito
{ "motivo": "Error en los datos del comprador" }
```

La nota se guarda y se envía al SRI simulado, que responde según `SGRH_SRI_SIMULADO`:

| Estado de la nota | Factura | Siguiente paso |
|---|---|---|
| `AUTORIZADA` | `ANULADA` | Se puede emitir otra factura para la reserva, con el número siguiente |
| `RECHAZADA` | Sigue `AUTORIZADA` | Reenviar con `POST /api/v1/facturas/{id}/nota-credito/reenvio` |
| `PENDIENTE_ENVIO` (sin respuesta) | Sigue `AUTORIZADA` | Reenviar de la misma forma |

Limitaciones de la anulación:

- **La anulación no tiene efecto contable.** No genera asiento ni devolución, y no cambia los pagos: el ingreso ya registrado no se revierte y sigue en el libro diario.
- No hay reintentos automáticos: si el SRI no responde, hay que reenviar la nota a mano.
- La nota no tiene número propio ni guarda su XML, porque el modelo de datos no los incluye.

## Correo de confirmación

Cuando una reserva pasa a `CONFIRMADA`, el cliente recibe un correo con el nombre del hotel, el código, las fechas, las habitaciones, el total con IVA y la política de cancelación. Una tarea lo envía cada minuto. Si falla, lo reintenta cada minuto y, tras 60 intentos, la notificación pasa a `ERROR` y se puede reenviar a mano. Un fallo del correo no afecta a la reserva ni al pago.

Las variables son opcionales y se leen al arrancar:

| Variable | Contenido | Por defecto |
|---|---|---|
| `SGRH_SMTP_SERVIDOR` | Servidor SMTP | Vacío |
| `SGRH_SMTP_PUERTO` | Puerto; no se admite TLS implícito (465) | `587` |
| `SGRH_SMTP_USUARIO` | Usuario; vacío si el servidor no pide autenticación | Vacío |
| `SGRH_SMTP_CLAVE` | Contraseña del usuario | Vacío |
| `SGRH_SMTP_REMITENTE` | Dirección que envía los correos | Vacío |
| `SGRH_SMTP_STARTTLS` | `true` exige cifrado: si el servidor no lo ofrece, no se envía nada. `false`, solo para pruebas locales | `true` |

Sin servidor o sin remitente, la aplicación arranca igual y cada envío cuenta como fallido.

### Probar con un servidor SMTP local

[Mailpit](https://mailpit.axllent.org) recibe los correos sin entregarlos a nadie:

```bash
docker run -d --name sgrh-mail -p 1025:1025 -p 8025:8025 axllent/mailpit

export SGRH_SMTP_SERVIDOR=localhost
export SGRH_SMTP_PUERTO=1025
export SGRH_SMTP_REMITENTE=reservas@hotel.example
export SGRH_SMTP_STARTTLS=false
./mvnw spring-boot:run
```

En Fish, usa `set -gx SGRH_SMTP_SERVIDOR localhost`, y lo mismo con las demás.

1. Crea una reserva con un `anticipo` que alcance el mínimo; antes debe existir una regla contable `PAGO`.
2. En menos de un minuto, el correo aparece en <http://localhost:8025>.
3. Consulta `GET /api/v1/reservas/{id}/notificaciones`: el estado es `ENVIADA`.
4. Para ver los reintentos, detén el buzón con `docker stop sgrh-mail`, confirma otra reserva y observa cómo aumenta `intentos`. Al iniciarlo de nuevo con `docker start sgrh-mail`, el correo llega. Mailpit guarda los correos en memoria: al detenerlo se pierden los anteriores.

## Exportar reportes

Cada reporte se descarga en PDF o Excel añadiendo `/exportacion` a su ruta y el parámetro `formato` (`PDF` o `XLSX`):

```bash
curl -OJ "http://localhost:8080/api/v1/reportes/libro-diario/exportacion?desde=2026-12-01&hasta=2026-12-28&formato=XLSX" \
  -H "Authorization: Bearer <token>"
```

- El archivo tiene las mismas filas, orden y totales que la consulta, con las mismas validaciones y permisos.
- Es la única respuesta que no usa `ResponseRest`: un `200` devuelve el archivo. Los errores siguen llegando en JSON.
- Las fechas van en formato dd/mm/aaaa, con la hora del hotel, y los montos en USD con dos decimales. En Excel son fechas y números reales.
- El archivo se genera en memoria y no se guarda en el servidor.
- En el PDF, los caracteres que no son latinos, griegos ni cirílicos (por ejemplo, los chinos) se ven como `?`. El Excel los conserva.

## Antes de cobrar o registrar gastos: reglas contables

Los pagos y anticipos se rechazan con `422` mientras no exista una regla contable `PAGO`. Después de crear el plan de cuentas, registra una regla por forma de pago, o una sola sin `formaPago` que sirva para todas:

```json
POST /api/v1/reglas-contables
{ "operacion": "PAGO", "formaPago": "EFECTIVO", "cuentaDebeCodigo": "1.1.01", "cuentaHaberCodigo": "4.1.01" }
```

Los gastos necesitan, de la misma forma, una regla `GASTO`. El asiento carga la cuenta del propio gasto y abona la cuenta del **haber** de la regla (por ejemplo, caja o bancos). La API también exige una cuenta en el debe al crear la regla, pero los gastos no la usan:

```json
POST /api/v1/reglas-contables
{ "operacion": "GASTO", "formaPago": "EFECTIVO", "cuentaDebeCodigo": "5.1.01", "cuentaHaberCodigo": "1.1.01" }
```

Las cuentas son de ejemplo: todas deben existir, estar activas y ser de movimiento.

## Cómo probar la API

1. Abre Swagger UI en <http://localhost:8080/swagger-ui.html>. La especificación OpenAPI está en <http://localhost:8080/v3/api-docs>.
2. Inicia sesión:

   ```bash
   curl -s -X POST http://localhost:8080/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"usuario":"admin","clave":"CambiaEstaClave2026"}'
   ```

   La respuesta trae el token en `data[0].token`. Es válido 8 horas.
3. Envía el token en cada petición protegida:

   ```bash
   curl -s http://localhost:8080/api/v1/usuarios -H "Authorization: Bearer <token>"
   ```

   En Swagger UI, usa el botón **Authorize** y pega el token.

En cada petición se comprueba en la base que el usuario sigue activo y se usa su perfil actual:

- Si se desactiva al usuario, su token deja de valer al instante (`401`).
- Si cambia su perfil, el mismo token pasa a tener los permisos nuevos.
- El bloqueo por 5 intentos fallidos impide volver a iniciar sesión, pero no cierra las sesiones abiertas.

## Endpoints disponibles

| Método | Ruta | Descripción | Perfil autorizado |
|---|---|---|---|
| POST | `/api/v1/auth/login` | Iniciar sesión y obtener el JWT | Público |
| POST | `/api/v1/usuarios` | Crear usuario | ADMINISTRADOR |
| GET | `/api/v1/usuarios` | Listar usuarios (paginado con `page` y `size`) | ADMINISTRADOR |
| GET | `/api/v1/usuarios/{id}` | Consultar usuario | ADMINISTRADOR |
| PUT | `/api/v1/usuarios/{id}` | Editar usuario; la contraseña es opcional | ADMINISTRADOR |
| PATCH | `/api/v1/usuarios/{id}/activacion` | Activar o desactivar usuario | ADMINISTRADOR |
| PATCH | `/api/v1/usuarios/{id}/desbloqueo` | Desbloquear una cuenta bloqueada por intentos fallidos | ADMINISTRADOR |
| POST | `/api/v1/parametros` | Crear una nueva versión de los parámetros del hotel | ADMINISTRADOR |
| GET | `/api/v1/parametros/vigente` | Consultar los parámetros vigentes | ADMINISTRADOR |
| GET | `/api/v1/parametros` | Historial de versiones de parámetros (paginado) | ADMINISTRADOR |
| POST | `/api/v1/cuentas-contables` | Crear cuenta contable | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/cuentas-contables` | Listar el plan de cuentas (paginado); `soloRaices=true` muestra solo el primer nivel | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/cuentas-contables/{codigo}` | Consultar cuenta contable | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/cuentas-contables/{codigo}/subcuentas` | Listar las subcuentas directas (paginado) | ADMINISTRADOR, CONTADOR |
| PUT | `/api/v1/cuentas-contables/{codigo}` | Editar cuenta contable; el código no cambia | ADMINISTRADOR, CONTADOR |
| PATCH | `/api/v1/cuentas-contables/{codigo}/activacion` | Activar o desactivar cuenta contable | ADMINISTRADOR, CONTADOR |
| DELETE | `/api/v1/cuentas-contables/{codigo}` | Eliminar una cuenta sin subcuentas, reglas contables ni movimientos | ADMINISTRADOR, CONTADOR |
| POST | `/api/v1/reglas-contables` | Crear regla contable | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/reglas-contables` | Listar reglas contables (paginado) | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/reglas-contables/{id}` | Consultar regla contable | ADMINISTRADOR, CONTADOR |
| PUT | `/api/v1/reglas-contables/{id}` | Editar regla contable | ADMINISTRADOR, CONTADOR |
| POST | `/api/v1/clientes` | Registrar cliente | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/clientes` | Listar clientes (paginado); `busqueda` filtra por parte de la identificación o de los nombres o razón social, sin distinguir mayúsculas ni tildes | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/clientes/{id}` | Consultar cliente | ADMINISTRADOR, RECEPCIONISTA |
| PUT | `/api/v1/clientes/{id}` | Editar cliente | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/clientes/{id}/historial` | Historial de reservas (paginado), con totales de reservas, No-show y valor facturado | ADMINISTRADOR, GERENTE, RECEPCIONISTA |
| POST | `/api/v1/clientes/{id}/solicitudes-datos` | Registrar una solicitud de eliminación o rectificación de datos | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/clientes/{id}/solicitudes-datos` | Listar las solicitudes del cliente (paginado) | ADMINISTRADOR, RECEPCIONISTA |
| PATCH | `/api/v1/clientes/{id}/solicitudes-datos/{solicitudId}/atencion` | Marcar una solicitud como atendida | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/tipos-habitacion` | Crear tipo de habitación | ADMINISTRADOR |
| GET | `/api/v1/tipos-habitacion` | Listar tipos de habitación (paginado) | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/tipos-habitacion/{id}` | Consultar tipo de habitación | ADMINISTRADOR, RECEPCIONISTA |
| PUT | `/api/v1/tipos-habitacion/{id}` | Editar tipo de habitación | ADMINISTRADOR |
| POST | `/api/v1/habitaciones` | Crear habitación | ADMINISTRADOR |
| GET | `/api/v1/habitaciones` | Listar habitaciones (paginado); filtros `tipoId` y `estado` | ADMINISTRADOR, RECEPCIONISTA, AMA_DE_LLAVES |
| GET | `/api/v1/habitaciones/{id}` | Consultar habitación | ADMINISTRADOR, RECEPCIONISTA, AMA_DE_LLAVES |
| PUT | `/api/v1/habitaciones/{id}` | Editar habitación | ADMINISTRADOR |
| PATCH | `/api/v1/habitaciones/{id}/mantenimiento` | Iniciar o terminar el mantenimiento | ADMINISTRADOR |
| PATCH | `/api/v1/habitaciones/{id}/limpieza` | Terminar la limpieza: de `EN_LIMPIEZA` a `DISPONIBLE` | ADMINISTRADOR, AMA_DE_LLAVES |
| POST | `/api/v1/tarifas` | Crear tarifa | ADMINISTRADOR |
| GET | `/api/v1/tarifas` | Listar tarifas (paginado); filtro `tipoId` | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/tarifas/{id}` | Consultar tarifa | ADMINISTRADOR, RECEPCIONISTA |
| PUT | `/api/v1/tarifas/{id}` | Editar tarifa | ADMINISTRADOR |
| GET | `/api/v1/disponibilidad` | Habitaciones libres (paginado) para `llegada`, `salida` y `huespedes`, con precio por noche, IVA y total | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/reservas` | Crear reserva, con `anticipo` opcional | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/reservas` | Listar reservas (paginado); filtros `desde`, `hasta` y `estado` | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| GET | `/api/v1/reservas/{id}` | Consultar reserva | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| PUT | `/api/v1/reservas/{id}` | Modificar fechas, habitaciones y huéspedes | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/reservas/{id}/cancelacion` | Cancelar; `sinPenalidad` solo para ADMINISTRADOR y GERENTE | ADMINISTRADOR, GERENTE, RECEPCIONISTA |
| POST | `/api/v1/reservas/{id}/check-in` | Registrar los huéspedes y ocupar las habitaciones | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/reservas/{id}/check-out` | Registrar la salida; `autorizarSaldo` solo para ADMINISTRADOR y GERENTE | ADMINISTRADOR, GERENTE, RECEPCIONISTA |
| POST | `/api/v1/reservas/{id}/pagos` | Registrar un pago; devuelve el saldo actualizado | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/reservas/{id}/pagos` | Listar los pagos de la reserva (paginado) | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| GET | `/api/v1/reservas/{id}/notificaciones` | Listar los correos de confirmación de la reserva (paginado) | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/notificaciones/{id}/reenvio` | Volver a enviar un correo en `ERROR` | ADMINISTRADOR, RECEPCIONISTA |
| POST | `/api/v1/reservas/{id}/facturas` | Emitir la factura y enviarla al SRI simulado; `clienteId` o `consumidorFinal` opcionales | ADMINISTRADOR, RECEPCIONISTA |
| GET | `/api/v1/reservas/{id}/facturas` | Listar las facturas de la reserva (paginado) | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| GET | `/api/v1/facturas/{id}` | Consultar factura | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| POST | `/api/v1/facturas/{id}/reenvio` | Reenviar una factura en `ERROR_ENVIO` | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| POST | `/api/v1/facturas/{id}/nota-credito` | Anular una factura `AUTORIZADA`; `motivo` obligatorio | ADMINISTRADOR, CONTADOR |
| GET | `/api/v1/facturas/{id}/nota-credito` | Consultar la nota de crédito de la factura | ADMINISTRADOR, RECEPCIONISTA, CONTADOR |
| POST | `/api/v1/facturas/{id}/nota-credito/reenvio` | Reenviar una nota `RECHAZADA` o `PENDIENTE_ENVIO` | ADMINISTRADOR, CONTADOR |
| POST | `/api/v1/gastos` | Registrar un gasto con su asiento contable | ADMINISTRADOR, GERENTE, CONTADOR |
| GET | `/api/v1/gastos` | Listar gastos (paginado); filtros `desde` y `hasta` | ADMINISTRADOR, GERENTE, CONTADOR |
| GET | `/api/v1/gastos/{id}` | Consultar gasto | ADMINISTRADOR, GERENTE, CONTADOR |
| GET | `/api/v1/reportes/libro-diario` | Libro diario de `desde` a `hasta`, con totales de debe y haber | ADMINISTRADOR, GERENTE, CONTADOR |
| GET | `/api/v1/reportes/huespedes` | Huéspedes con check-in de `desde` a `hasta` | ADMINISTRADOR, GERENTE |
| GET | `/api/v1/reportes/ocupacion` | Ocupación de `desde` a `hasta`; `agrupacion` es `DIARIA` o `MENSUAL` | ADMINISTRADOR, GERENTE |
| GET | `/api/v1/reportes/libro-diario/exportacion` | Descargar el libro diario; `formato` es `PDF` o `XLSX` | ADMINISTRADOR, GERENTE, CONTADOR |
| GET | `/api/v1/reportes/huespedes/exportacion` | Descargar el registro de huéspedes | ADMINISTRADOR, GERENTE |
| GET | `/api/v1/reportes/ocupacion/exportacion` | Descargar el registro de ocupación | ADMINISTRADOR, GERENTE |

Reglas de negocio:

- Las contraseñas tienen 8 caracteres o más y se guardan con BCrypt.
- Tras 5 intentos fallidos la cuenta se bloquea hasta que un Administrador la desbloquee.
- Un usuario inactivo no puede iniciar sesión.
- Cada cambio de parámetros crea una versión nueva, sin modificar las anteriores.
- El código de cada cuenta contable es único, y el de una subcuenta empieza por el de su cuenta padre y un punto (`1.1` → `1.1.01`).
- Una cuenta de movimiento no puede tener subcuentas.
- Una regla contable corresponde a la operación `PAGO` o `GASTO` y usa dos cuentas distintas, activas y de movimiento.
- La identificación de cada cliente es única; la cédula y el RUC deben tener un dígito verificador válido.
- No se guarda un cliente sin su consentimiento para el tratamiento de datos personales.
- Una solicitud de eliminación de datos solo se registra: no borra ni anonimiza al cliente.
- El historial de un cliente incluye sus reservas en cualquier estado, de la llegada más reciente a la más antigua. El valor facturado es el de la factura `AUTORIZADA` de cada reserva, aunque esté a otro nombre; sin ella, `0.00`. Los totales son los de todo el historial, no los de la página.
- El nombre de cada tipo de habitación (sin distinguir mayúsculas) y el número de cada habitación son únicos.
- Dos tarifas del mismo tipo de habitación no pueden compartir ningún día. El precio no incluye IVA.
- Una habitación se crea `DISPONIBLE`, y solo desde ese estado puede pasar a `MANTENIMIENTO`.
- Una habitación no puede estar en dos reservas con noches en común, ni siquiera si se crean a la vez; el día de salida de una puede ser el de llegada de otra.
- Cada noche conserva el precio de la tarifa vigente en su fecha. Sin tarifa para todas las noches no se puede reservar.
- Una reserva tiene al menos un adulto, y sus huéspedes no superan la capacidad de las habitaciones elegidas.
- El total incluye IVA, con redondeo a 2 decimales (mitad hacia arriba).
- Los pagos de una reserva no superan su total con IVA, y solo se aceptan si está `PENDIENTE`, `CONFIRMADA` o `EN_CURSO`. Un pago no se edita ni se elimina.
- Una reserva `PENDIENTE` o `CONFIRMADA` con el plazo de check-in vencido no admite pagos (`409`). Si sigue `PENDIENTE`, se pueden cambiar sus fechas antes de cobrar.
- Una reserva `PENDIENTE` pasa a `CONFIRMADA` cuando sus pagos alcanzan el porcentaje de anticipo de los parámetros con los que se creó.
- Cada vez que una reserva pasa a `CONFIRMADA` se envía un correo al cliente; modificarla después no envía otro. Si se cancela o pasa a `NO_SHOW` antes del envío, el correo queda `DESCARTADA`.
- Cada pago genera un ingreso y un asiento cuadrado de dos líneas. Si algo falla, no se guarda nada; tampoco la reserva, si el pago era su anticipo.
- El asiento usa la regla `PAGO` de la forma de pago; si no hay, la regla `PAGO` sin forma de pago. Debe haber exactamente una.
- Una cuenta contable con movimientos no se puede eliminar, cambiar de tipo ni dejar de ser de movimiento.
- Una reserva solo se modifica o cancela si está `PENDIENTE` o `CONFIRMADA`. Al modificarla se recalculan todas sus noches con las tarifas actuales, y el nuevo total no puede ser menor que lo pagado.
- Una cancelación con menos horas de anticipación que las permitidas genera una penalidad sobre lo pagado, según los parámetros de la reserva. No hay devoluciones.
- El check-in se admite desde las 00:00 de la fecha de llegada hasta la hora de check-out del día siguiente, inclusive, según los parámetros de la reserva. Llegar de madrugada no cambia las fechas, las noches ni el total.
- El check-in exige la reserva `CONFIRMADA`, las habitaciones `DISPONIBLE` y exactamente un huésped titular.
- Una reserva `CONFIRMADA` sin check-in pasa a `NO_SHOW` cuando termina ese plazo, y sus habitaciones quedan libres para otras reservas. Lo hace una tarea al arrancar la aplicación y cada 5 minutos. No genera penalidad, devolución ni asiento, y los pagos se conservan. Las `PENDIENTE` no vencen: hay que cancelarlas.
- El check-out exige saldo cero, o la autorización de un Gerente o Administrador. Un saldo autorizado ya no se puede cobrar después.
- Solo se factura una reserva `FINALIZADA`, y cada una tiene como máximo una factura vigente. Tras un rechazo se puede emitir otra, con un número nuevo.
- La factura sale a nombre del cliente de la reserva, de otro cliente o de consumidor final; en este último caso, el total no puede superar el máximo de los parámetros de la reserva.
- Los números de factura son consecutivos y sin saltos, también con emisiones simultáneas.
- La factura se guarda antes de enviarla: la respuesta es `201` aunque el SRI no responda o la rechace, y el campo `estado` indica el resultado.
- Una factura `AUTORIZADA` no se puede editar ni eliminar, ni siquiera desde la base de datos. Solo pasa a `ANULADA` cuando el SRI autoriza su nota de crédito, que es única.
- El historial del cliente no cuenta las facturas `ANULADA`.
- Un gasto exige una cuenta activa, de tipo `GASTO` y de movimiento, y su fecha no puede ser posterior a hoy. No se edita ni se elimina.
- No se admiten dos gastos con el mismo proveedor y número de comprobante, sin distinguir mayúsculas ni espacios en los extremos, ni siquiera si se registran a la vez: el segundo recibe `409`.
- Cada gasto genera un asiento cuadrado con su misma fecha, según la regla `GASTO` de su forma de pago o, si no hay, la que no tiene forma de pago. Debe haber exactamente una. Si algo falla, no se guarda nada.
- Los reportes incluyen las dos fechas del rango, que no puede superar 366 días, y no se paginan: sus totales son los de todo el rango.
- El registro de huéspedes usa la fecha real de check-in en `America/Guayaquil`. Si el huésped sigue alojado, `salida` es nula y `salidaPrevista` indica la fecha de la reserva.
- La ocupación cuenta las noches de reservas `EN_CURSO` o `FINALIZADA`, con precios sin IVA (de una `FINALIZADA`, solo las anteriores a la fecha del check-out: tras una salida anticipada, las noches restantes no cuentan ni suman), frente al total actual de habitaciones, sin descontar las que están en mantenimiento. No admite fechas posteriores a hoy.
- Siempre queda al menos un Administrador activo, aunque dos se desactiven o se cambien el perfil entre sí a la vez: el segundo recibe `409`.
- Las cuentas contables se bloquean mientras se usan: una subcuenta, una regla, un pago o un gasto no pueden guardarse con una cuenta que otra operación está cambiando. Los pagos y gastos no se esperan entre sí por usar las mismas cuentas.
- Toda creación, modificación o eliminación queda registrada en la bitácora.
