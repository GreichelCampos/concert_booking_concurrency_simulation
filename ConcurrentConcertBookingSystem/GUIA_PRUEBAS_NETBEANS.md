# Guia de pruebas en NetBeans

## Alcance
- Este repositorio contiene dos proyectos Maven separados:
  `client` y `server`.
- El flujo correcto de prueba siempre es:
  1. iniciar `server`
  2. luego abrir una o varias instancias de `client`

## Versiones de tecnologias recomendadas
- `Java / JDK`:
  usar `JDK 21` como base recomendada.
- `Compatibilidad de ejecucion`:
  el proyecto tambien puede ejecutarse con versiones superiores compatibles, por ejemplo `JDK 25`, siempre que soporten aplicaciones compiladas con `release 21`.
- `Maven`:
  usar una version reciente de Maven 3, de preferencia `3.9.x` o superior.
- `NetBeans`:
  usar una version reciente con soporte estable para Maven y JavaFX, por ejemplo `NetBeans 21` o superior.
- `JavaFX`:
  `21`
- `Gson`:
  `2.13.2`
- `MaterialFX`:
  `11.16.1`

## Versiones declaradas en el proyecto
- En ambos modulos, el compilador Maven esta configurado con:
  `maven.compiler.release=21`
- Referencia:
  [client/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/pom.xml)
  y
  [server/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/pom.xml)
- Dependencias del modulo `client`:
  - `JavaFX 21`
  - `MaterialFX 11.16.1`
- Dependencias del modulo `server`:
  - `JavaFX 21`
  - `Gson 2.13.2`

## Preparacion en NetBeans
- Abrir solo dos proyectos en NetBeans:
  [client/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/pom.xml)
  y
  [server/pom.xml](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/pom.xml)
- Verificar que NetBeans muestre unicamente:
  `concert-booking-client` y `concert-booking-server`.
- Verificar que NetBeans use `JDK 21` o una version superior compatible con `release 21`.
- Verificar que Maven este instalado y disponible si se desea compilar por linea de comandos.
- Ejecutar `Clean and Build` en ambos proyectos.
- El servidor se inicia primero.
- El cliente se inicia despues.

## Archivos de datos reales del servidor
- Los datos persistidos viven en:
  [server/data](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data)
- Para una entrega limpia, los archivos actuales deben quedar asi:
  - [usuarios.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/usuarios.json): con usuarios de prueba
  - [vip.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/vip.json): asientos en estado inicial
  - [preferencial.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/preferencial.json): asientos en estado inicial
  - [general.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/general.json): asientos en estado inicial
  - [reservations.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/reservations.json): vacio
  - [log.json](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/data/log.json): vacio
- Usuarios de prueba actualmente presentes:
  `Greichel`, `Andrea`, `Massi`, `usuario1`, `usuario2`, `Greichel Campos Jimenez`
- Nota:
  si se escribe un usuario nuevo en el login, el sistema lo registra automaticamente.

## Prueba base en NetBeans
- Iniciar primero el servidor TCP:
  abrir
  [ServerLauncher.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/ServerLauncher.java)
  y ejecutar `Run File` (`Shift+F6`).
- Mantener abierta la ventana del servidor durante todas las pruebas cliente.
- Para apagar el servidor:
  cerrar esa ventana o presionar `Detener servidor`.
- Luego abrir el modulo `client` y ejecutar `Run Project` (`F6`).
- Si se necesita otra instancia cliente para simular concurrencia, ejecutar `Run Project` otra vez sobre `client`.

## Configuracion TCP actual
- Si no se configura nada:
  el servidor escucha en `0.0.0.0:5050`
  y el cliente intenta conectarse a `127.0.0.1:5050`.
- Referencia:
  [TcpConnectionSettings.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/network/TcpConnectionSettings.java)
  y
  [TcpConnectionSettings.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/src/main/java/cr/ac/una/concurrentconcertbookingsystem/network/TcpConnectionSettings.java)
- En la computadora servidor se puede definir:
  `CONCERT_SERVER_BIND_HOST=0.0.0.0`
- En la computadora cliente se debe definir:
  `CONCERT_SERVER_HOST=IP_DEL_SERVIDOR`
- En ambos lados se puede cambiar el puerto con:
  `CONCERT_SERVER_PORT=5050`
- Tambien se puede usar propiedades Java:
  `-Dconcert.server.bindHost=0.0.0.0`
  `-Dconcert.server.host=192.168.1.50`
  `-Dconcert.server.port=5050`

## Artefactos ejecutables para entrega
- Los artefactos finales de entrega actuales son `.jar`, no `.exe`.
- Despues de `Clean and Build`, los archivos esperados son:
  [server/target/concert-booking-server-1.0-all.jar](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/target/concert-booking-server-1.0-all.jar)
  y
  [client/target/concert-booking-client-1.0-all.jar](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/target/concert-booking-client-1.0-all.jar)
- Estos `.jar` se generan por el `maven-shade-plugin` configurado en ambos `pom.xml`.

## Como probar los .jar fuera de NetBeans
- Requisito:
  tener Java instalado compatible con `release 21`.
- Para probar el servidor con `.jar`, conviene copiar juntos:
  - `concert-booking-server-1.0-all.jar`
  - la carpeta `data`
- El servidor ya resuelve la carpeta `data` fuera de NetBeans buscando una carpeta cercana al `.jar`.
- Referencia:
  [AppDataPaths.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/AppDataPaths.java)
- Ejemplo de ejecucion del servidor:

```bash
java -jar concert-booking-server-1.0-all.jar
```

- Ejemplo de ejecucion del cliente:

```bash
java -jar concert-booking-client-1.0-all.jar
```

- Para abrir varios clientes:
  ejecutar el `.jar` del cliente varias veces.
- En Windows se pueden crear accesos directos al `.jar` del servidor y al `.jar` del cliente para facilitar la prueba.

## Prueba 1: arranque cliente-servidor
- Con el servidor ya activo, ejecutar `Run Project` (`F6`) sobre `client`.
- Alternativa fuera de NetBeans:
  ejecutar primero el `.jar` del servidor y luego el `.jar` del cliente.
- Resultado esperado:
  la aplicacion cliente abre normalmente y se conecta al servidor TCP ya iniciado.
- Resultado esperado:
  si el servidor no esta activo, el cliente muestra un mensaje indicando que primero debe iniciarse el servidor.
- Referencia del mensaje:
  [App.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/client/src/main/java/cr/ac/una/concurrentconcertbookingsystem/App.java)

## Prueba 2: dos usuarios compiten por el mismo asiento
- Ejecutar dos instancias del cliente.
- Iniciar sesion con usuarios distintos, por ejemplo `usuario1` y `usuario2`.
- En ambas ventanas entrar al modulo de reservas.
- Elegir la misma zona y seleccionar el mismo asiento, por ejemplo `A1`.
- Confirmar la reserva en las dos ventanas casi al mismo tiempo.
- Resultado esperado:
  solo una reserva se completa.
- Resultado esperado:
  la otra ventana recibe un mensaje indicando que el asiento ya no esta disponible.
- Resultado esperado:
  en el panel principal cambian los contadores de disponibles y reservados.

## Prueba 3: compra exitosa
- Desde una ventana con reserva activa, presionar `Comprar`.
- Resultado esperado:
  la reserva cambia a compra confirmada.
- Resultado esperado:
  el asiento pasa de `RESERVADO` a `VENDIDO`.
- Resultado esperado:
  la bitacora registra la compra.

## Prueba 4: cancelacion manual
- Hacer una reserva activa.
- Presionar `Cancelar reserva`.
- Resultado esperado:
  los asientos vuelven a `AVAILABLE`.
- Resultado esperado:
  la bitacora registra la cancelacion.

## Prueba 5: expiracion por TTL
- Hacer una reserva y no comprarla.
- Esperar el TTL configurado en el servidor.
- Valor actual:
  `2 minutos`.
- Referencia:
  [ReservationManager.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/ReservationManager.java#L33)
- Resultado esperado:
  la reserva expira automaticamente.
- Resultado esperado:
  los asientos vuelven a estar disponibles.
- Resultado esperado:
  la bitacora registra la expiracion.

## Prueba 6: simulacion concurrente rapida
- En NetBeans abrir:
  [ConcurrentReservationSimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/ConcurrentReservationSimulation.java)
- Ejecutar `Run File` (`Shift+F6`).
- Resultado esperado:
  en consola se ve competencia entre hilos, una compra exitosa, una cancelacion manual, una expiracion automatica y el estado final de la zona.
- Importante:
  los nombres `Ana`, `Luis`, `Marta`, `Pedro` y `Carla` no vienen de `usuarios.json`.
- Importante:
  en la simulacion son actores de prueba creados a mano para forzar casos concurrentes sobre el motor de reservas.

## Prueba 7: verificacion minima de entrega con .jar
- Copiar a una carpeta de prueba:
  - el `.jar` del servidor
  - la carpeta `data`
  - el `.jar` del cliente
- Ejecutar el servidor con `java -jar`.
- Ejecutar el cliente con `java -jar`.
- Ejecutar el cliente una segunda vez.
- Iniciar sesion en ambas ventanas con usuarios distintos.
- Intentar reservar el mismo asiento.
- Resultado esperado:
  el flujo funciona igual que en NetBeans.
- Resultado esperado:
  el servidor sigue leyendo y escribiendo en la carpeta `data` copiada junto al `.jar`.
