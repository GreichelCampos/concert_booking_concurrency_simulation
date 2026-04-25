# Guia de pruebas en NetBeans

## Preparacion
- Abrir solo dos proyectos en NetBeans:
  `client/pom.xml` y `server/pom.xml`.
- Verificar que NetBeans muestre unicamente:
  `concert-booking-client` y `concert-booking-server`.
- El proyecto que se levanta primero es `server`.
- El proyecto que se abre despues es `client`.
- Verificar que NetBeans use `JDK 21`.
- Ejecutar `Clean and Build` en cada proyecto.
- Iniciar primero el servidor TCP:
  en el modulo `server`, abrir
  `server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/ServerLauncher.java`
  y ejecutar `Run File` (`Shift+F6`).
- Mantener abierta la ventana del servidor durante todas las pruebas cliente.
- Para apagar el servidor:
  cerrar esa ventana o presionar `Detener servidor`.
- Luego abrir el modulo `client` y ejecutar `Run Project` (`F6`).
- Usuarios reales ya presentes en `data/usuarios.json` del proyecto `server`:
  `Greichel`, `Andrea`, `Massi`, `usuario1`, `usuario2`.
- Nota:
  Si se escribe un usuario nuevo en el login, el sistema lo registra automaticamente.

## Configuracion para Fase 3
- El servidor ya puede escuchar fuera de la misma computadora.
- Si no se configura nada:
  el servidor escucha en `0.0.0.0:5050` y el cliente intenta conectarse a `127.0.0.1:5050`.
- En la computadora servidor se puede definir:
  `CONCERT_SERVER_BIND_HOST=0.0.0.0`
- En la computadora cliente se debe definir:
  `CONCERT_SERVER_HOST=IP_DEL_SERVIDOR`
- En ambos lados se puede cambiar el puerto con:
  `CONCERT_SERVER_PORT=5050`
- Tambien se puede usar propiedades Java en vez de variables de entorno:
  `-Dconcert.server.bindHost=0.0.0.0`
  `-Dconcert.server.host=192.168.1.50`
  `-Dconcert.server.port=5050`

## Empaquetado
- Los dos ejecutables finales que interesan para la entrega son:
  `server/target/concert-booking-server-1.0-all.jar`
  `client/target/concert-booking-client-1.0-all.jar`
- Cada uno se puede generar por separado desde su propio proyecto Maven.

## Prueba 1: arranque cliente-servidor
- Con el servidor ya activo, ejecutar `Run Project` (`F6`) sobre el modulo `client`.
- Resultado esperado:
  La aplicacion cliente abre normalmente y se conecta al servidor TCP ya iniciado.
- Resultado esperado:
  Si el servidor no esta activo, el cliente muestra un mensaje indicando que primero debe levantarse `ServerLauncher.java`.

## Prueba 2: dos usuarios compiten por el mismo asiento
- Ejecutar `Run Project` dos veces sobre `client` para abrir dos ventanas cliente de la app.
- Iniciar sesion con usuarios distintos, por ejemplo `usuario1` y `usuario2`.
- En ambas ventanas entrar a reservas, elegir la misma zona y seleccionar el mismo asiento, por ejemplo `A1`.
- Confirmar la reserva en las dos ventanas casi al mismo tiempo.
- Resultado esperado:
  Solo una reserva se completa.
- Resultado esperado:
  La otra ventana recibe un mensaje indicando que el asiento ya no esta disponible.
- Resultado esperado:
  En el panel principal cambian los contadores de disponibles y reservados.

## Prueba 3: compra exitosa
- Desde una ventana con reserva activa, presionar `Comprar`.
- Resultado esperado:
  La reserva cambia a compra confirmada.
- Resultado esperado:
  El asiento pasa de `RESERVADO` a `VENDIDO`.
- Resultado esperado:
  La bitacora registra la compra.

## Prueba 4: cancelacion manual
- Hacer una reserva activa.
- Presionar `Cancelar reserva`.
- Resultado esperado:
  Los asientos vuelven a `DISPONIBLE`.
- Resultado esperado:
  La bitacora registra la cancelacion.

## Prueba 5: expiracion por TTL
- Hacer una reserva y no comprarla.
- Esperar el TTL configurado en el servidor.
- Valor actual:
  `2 minutos`.
- Referencia:
  `server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/ReservationManager.java`
- Resultado esperado:
  La reserva expira automaticamente.
- Resultado esperado:
  Los asientos vuelven a estar disponibles.
- Resultado esperado:
  La bitacora registra la expiracion.

## Prueba 6: simulacion concurrente rapida
- En NetBeans abrir:
  `server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/ConcurrentReservationSimulation.java`
- Ejecutar `Run File` (`Shift+F6`).
- Resultado esperado:
  En consola se ve competencia entre hilos, una compra exitosa, una expiracion automatica y el estado final de la zona.
- Importante:
  Los nombres `Ana`, `Luis`, `Marta` y `Pedro` no vienen de `data/usuarios.json`.
- Importante:
  En la simulacion son actores de prueba creados a mano para forzar casos concurrentes sobre el motor de reservas.
