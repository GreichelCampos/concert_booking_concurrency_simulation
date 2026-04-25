# Manual Unificado de Prueba del Proyecto

## Sistema Concurrente de Reservas para Concierto

## 1. Proposito del documento
Este documento unifica la informacion necesaria para probar el proyecto de forma clara y ordenada.

El objetivo es que cualquier persona pueda:

1. comprender que contiene el proyecto
2. conocer los requisitos para ejecutarlo
3. probarlo desde NetBeans
4. probarlo desde los archivos `.jar`
5. ejecutar las simulaciones de concurrencia y estres
6. validar que el sistema funciona correctamente

---

## 2. Estructura general del proyecto
El repositorio contiene dos proyectos Maven separados:

- `server`: contiene el servidor TCP, la logica de negocio, la persistencia y las simulaciones
- `client`: contiene la aplicacion JavaFX que usa el usuario final

Flujo correcto de uso:

1. primero se inicia el `server`
2. luego se abre una o varias instancias de `client`

---

## 3. Versiones de tecnologias recomendadas

### 3.1 Versiones recomendadas
- `Java / JDK`: `21` como base recomendada
- `Compatibilidad probada`: el proyecto tambien puede ejecutarse con versiones superiores compatibles, por ejemplo `JDK 25`
- `Maven`: `3.9.x` o superior
- `NetBeans`: `21` o superior

### 3.2 Versiones declaradas en el proyecto
- `maven.compiler.release=21`
- `JavaFX 21`
- `Gson 2.13.2`
- `MaterialFX 11.16.1`

Referencias:
- [client/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/pom.xml)
- [server/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/pom.xml)

---

## 4. Archivos importantes para la prueba

### 4.1 Archivos `.jar`
- Servidor:
  [server/target/concert-booking-server-1.0-all.jar](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/target/concert-booking-server-1.0-all.jar)
- Cliente:
  [client/target/concert-booking-client-1.0-all.jar](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/target/concert-booking-client-1.0-all.jar)

### 4.2 Carpeta de datos del servidor
- [server/data](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data)

### 4.3 Datos de prueba
Los archivos de datos del servidor son:

- [usuarios.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/usuarios.json)
- [vip.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/vip.json)
- [preferencial.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/preferencial.json)
- [general.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/general.json)
- [reservations.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/reservations.json)
- [log.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/log.json)

### 4.4 Estado recomendado para entrega
Para entregar el proyecto en estado limpio:

- `usuarios.json`: con usuarios de prueba
- `vip.json`, `preferencial.json`, `general.json`: con asientos en estado inicial
- `reservations.json`: vacio
- `log.json`: vacio

Usuarios de prueba actuales:

- `Greichel`
- `Andrea`
- `Massi`
- `usuario1`
- `usuario2`
- `Greichel Campos Jimenez`

Nota:
si se escribe un usuario nuevo en el login, el sistema lo registra automaticamente.

---

## 5. Configuracion TCP actual
Si no se configura nada:

- el servidor escucha en `0.0.0.0:5050`
- el cliente intenta conectarse a `127.0.0.1:5050`

Variables soportadas:

- `CONCERT_SERVER_BIND_HOST=0.0.0.0`
- `CONCERT_SERVER_HOST=IP_DEL_SERVIDOR`
- `CONCERT_SERVER_PORT=5050`

Tambien se pueden usar propiedades Java:

- `-Dconcert.server.bindHost=0.0.0.0`
- `-Dconcert.server.host=192.168.1.50`
- `-Dconcert.server.port=5050`

Referencias:
- [server TcpConnectionSettings.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/network/TcpConnectionSettings.java)
- [client TcpConnectionSettings.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/src/main/java/cr/ac/una/concurrentconcertbookingsystem/network/TcpConnectionSettings.java)

---

## 6. Opcion 1: como probar el proyecto desde NetBeans

### 6.1 Preparacion
1. Abrir NetBeans
2. Abrir los dos proyectos Maven:
   - [client/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/pom.xml)
   - [server/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/pom.xml)
3. Verificar que NetBeans use `JDK 21` o una version superior compatible con `release 21`
4. Ejecutar `Clean and Build` en ambos modulos

### 6.2 Como iniciar el servidor en NetBeans
1. Abrir:
   [ServerLauncher.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/ServerLauncher.java)
2. Ejecutar `Run File` (`Shift+F6`)
3. Debe abrirse la ventana del servidor
4. Esa ventana debe mantenerse abierta durante todas las pruebas del cliente

### 6.3 Como iniciar el cliente en NetBeans
1. Abrir el modulo `client`
2. Ejecutar `Run Project` (`F6`)
3. Debe abrirse la aplicacion cliente

### 6.4 Como abrir varios clientes en NetBeans
Para simular varios usuarios:

1. dejar abierto el servidor
2. ejecutar `Run Project` sobre `client`
3. ejecutar `Run Project` otra vez sobre `client`
4. usar usuarios distintos en cada ventana

### 6.5 Resultado esperado
- el cliente debe conectarse al servidor ya iniciado
- si el servidor no esta activo, el cliente muestra un mensaje indicando que primero debe iniciarse el servidor

Referencia del mensaje:
- [App.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/src/main/java/cr/ac/una/concurrentconcertbookingsystem/App.java)

---

## 7. Opcion 2: como probar el proyecto desde los archivos `.jar`

### 7.1 Requisitos
- tener Java instalado compatible con `release 21`
- tener el `.jar` del servidor
- tener el `.jar` del cliente
- tener la carpeta `data` junto al `.jar` del servidor

### 7.2 Organizacion recomendada de entrega
Se recomienda organizar la entrega asi:

```text
EntregaProyecto/
  server/
    concert-booking-server-1.0-all.jar
    data/
  client/
    concert-booking-client-1.0-all.jar
```

### 7.3 Como iniciar el servidor con `.jar`
1. Abrir una terminal dentro de la carpeta `server`
2. Ejecutar:

```bash
java -jar concert-booking-server-1.0-all.jar
```

3. Debe abrirse la ventana del servidor

### 7.4 Como iniciar el cliente con `.jar`
1. Abrir una terminal dentro de la carpeta `client`
2. Ejecutar:

```bash
java -jar concert-booking-client-1.0-all.jar
```

3. Debe abrirse la aplicacion cliente

### 7.5 Como abrir varios clientes
Ejecutar el `.jar` del cliente varias veces, una por cada usuario que se quiera simular.

### 7.6 Importante sobre la carpeta `data`
El servidor ya resuelve la carpeta `data` fuera de NetBeans buscando una carpeta cercana al `.jar`.

Referencia:
- [AppDataPaths.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/AppDataPaths.java)

### 7.7 Resultado esperado
- el servidor inicia correctamente
- uno o varios clientes pueden conectarse
- la informacion se sigue guardando en la carpeta `data`

---

## 8. Prueba funcional completa del sistema

### 8.1 Prueba de arranque
1. iniciar el servidor
2. iniciar un cliente
3. verificar que aparezca el login

### 8.2 Prueba de login
1. iniciar sesion con un usuario existente, por ejemplo:
   - `usuario1`
   - `usuario2`
   - `Greichel`
2. tambien se puede escribir un usuario nuevo para que el sistema lo registre automaticamente

### 8.3 Prueba de reserva normal
1. entrar al modulo de reservas
2. elegir una zona
3. seleccionar asientos
4. confirmar la reserva

Resultado esperado:
- la reserva se crea correctamente
- los asientos cambian a estado reservado

### 8.4 Prueba de compra
1. crear una reserva activa
2. presionar `Comprar`

Resultado esperado:
- la compra se confirma
- los asientos cambian a vendidos
- la bitacora registra el evento

### 8.5 Prueba de cancelacion
1. crear una reserva activa
2. presionar `Cancelar reserva`

Resultado esperado:
- la reserva se cancela
- los asientos vuelven a estar disponibles

### 8.6 Prueba de expiracion por TTL
1. crear una reserva
2. no comprarla ni cancelarla
3. esperar el TTL configurado

Valor actual:
- `2 minutos`

Referencia:
- [ReservationManager.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/ReservationManager.java#L33)

Resultado esperado:
- la reserva expira automaticamente
- los asientos se liberan
- la bitacora registra la expiracion

---

## 9. Prueba de concurrencia manual
Esta prueba demuestra que dos usuarios no pueden quedarse con el mismo asiento.

### 9.1 Pasos
1. iniciar el servidor
2. abrir dos clientes
3. iniciar sesion con usuarios distintos, por ejemplo:
   - `usuario1`
   - `usuario2`
4. entrar al modulo de reservas en ambos clientes
5. elegir la misma zona
6. intentar reservar el mismo asiento, por ejemplo `A1`
7. confirmar casi al mismo tiempo

### 9.2 Resultado esperado
- solo una reserva debe completarse
- el segundo cliente debe recibir un mensaje indicando que el asiento ya no esta disponible
- el sistema no debe vender o reservar dos veces el mismo asiento

### 9.3 Que demuestra esta prueba
- control de concurrencia correcto
- proteccion de recursos compartidos
- ausencia de duplicacion de reservas sobre el mismo asiento

---

## 10. Simulaciones automáticas disponibles
Las simulaciones se encuentran en:

[server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation)

Actualmente existen tres archivos de simulacion:

- [ConcurrentReservationSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/ConcurrentReservationSimulation.java)
- [TcpConcurrencySimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpConcurrencySimulation.java)
- [TcpSmokeSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpSmokeSimulation.java)

---

## 11. Como ejecutar las pruebas de concurrencia y estres

### 11.1 Simulacion 1: concurrencia local sin TCP
Archivo:
[ConcurrentReservationSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/ConcurrentReservationSimulation.java)

#### Como ejecutarla
1. abrir el archivo en NetBeans
2. ejecutar `Run File` (`Shift+F6`)

#### Que prueba
- competencia por el mismo asiento
- compra exitosa
- cancelacion manual
- expiracion automatica
- reutilizacion del asiento una vez liberado

#### Resultado esperado
- en consola se imprime evidencia detallada
- solo un usuario gana cuando existe conflicto por el mismo recurso

#### Importante
Los nombres `Ana`, `Luis`, `Marta`, `Pedro` y `Carla` pertenecen a la simulacion y no a `usuarios.json`.

### 11.2 Simulacion 2: concurrencia por TCP
Archivo:
[TcpConcurrencySimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpConcurrencySimulation.java)

#### Como ejecutarla
1. abrir el archivo en NetBeans
2. ejecutar `Run File` (`Shift+F6`)

#### Que prueba
- varios clientes TCP compitiendo al mismo tiempo
- reservas sobre el mismo asiento
- reservas multi-asiento con traslape
- expiracion y reutilizacion
- competencia por confirmar compra

#### Resultado esperado
- la consola debe terminar con un mensaje similar a:
  `tcp_concurrency=OK`

#### Que demuestra
- que la arquitectura cliente-servidor resiste competencia concurrente real a traves de sockets TCP

### 11.3 Simulacion 3: prueba de humo TCP
Archivo:
[TcpSmokeSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpSmokeSimulation.java)

#### Como ejecutarla
1. abrir el archivo en NetBeans
2. ejecutar `Run File` (`Shift+F6`)

#### Que prueba
- que el servidor responde consultas basicas
- que la conexion TCP funciona correctamente

#### Resultado esperado
- la consola debe mostrar un mensaje similar a:
  `tcp_smoke=OK`

### 11.4 Como interpretar la prueba de estres
En este proyecto, la prueba de estres disponible se representa principalmente por `TcpConcurrencySimulation`, porque ejecuta muchos intentos simultaneos sobre los mismos recursos.

Forma recomendada de validar estres:

1. ejecutar `TcpConcurrencySimulation.java`
2. revisar que no aparezcan inconsistencias
3. comprobar que solo una compra o una reserva gana cuando corresponde
4. verificar que la simulacion termina correctamente

Tambien se puede hacer una prueba manual ligera:

1. iniciar el servidor
2. abrir tres o mas clientes
3. usar varios usuarios
4. intentar reservar zonas y asientos al mismo tiempo
5. validar que el sistema mantenga consistencia

---

## 12. Resultado esperado general
Si todo esta funcionando correctamente:

- el servidor inicia sin errores
- uno o varios clientes pueden conectarse
- se pueden hacer reservas
- las compras y cancelaciones se procesan correctamente
- la expiracion automatica libera asientos
- dos usuarios no pueden reservar ni comprar el mismo asiento al mismo tiempo
- las simulaciones terminan sin inconsistencias

---

## 13. Resumen rápido para la profesora

### Forma 1: probar con `.jar`
1. abrir el servidor con:
   `java -jar concert-booking-server-1.0-all.jar`
2. abrir uno o varios clientes con:
   `java -jar concert-booking-client-1.0-all.jar`
3. probar login, reserva, compra, cancelacion y expiracion

### Forma 2: probar con NetBeans
1. correr [ServerLauncher.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/ServerLauncher.java)
2. correr el proyecto `client`
3. volver a correr `client` para abrir otra ventana

### Forma 3: probar concurrencia y estres
1. ejecutar [ConcurrentReservationSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/ConcurrentReservationSimulation.java)
2. ejecutar [TcpConcurrencySimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpConcurrencySimulation.java)
3. opcionalmente ejecutar [TcpSmokeSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpSmokeSimulation.java)

Con estas tres formas se valida el proyecto completo.
