# Guia de pruebas en NetBeans

## Preparacion
- Abrir el proyecto `ConcurrentConcertBookingSystem`.
- Verificar que NetBeans use `JDK 21`.
- Ejecutar `Clean and Build`.
- Usuarios reales ya presentes en `usuarios.json`:
  `Greichel`, `Andrea`, `Massi`, `usuario1`, `usuario2`.
- Nota:
  Si se escribe un usuario nuevo en el login, el sistema lo registra automaticamente.

## Prueba 1: arranque cliente-servidor
- Ejecutar `Run Project` (`F6`).
- Resultado esperado:
  La aplicacion abre normalmente y el servidor TCP se inicia en segundo plano.

## Prueba 2: dos usuarios compiten por el mismo asiento
- Ejecutar `Run Project` dos veces para abrir dos ventanas de la app.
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
  `src/main/java/cr/ac/una/concurrentconcertbookingsystem/service/ReservationManager.java`
- Resultado esperado:
  La reserva expira automaticamente.
- Resultado esperado:
  Los asientos vuelven a estar disponibles.
- Resultado esperado:
  La bitacora registra la expiracion.

## Prueba 6: simulacion concurrente rapida
- En NetBeans abrir:
  `Source Packages > cr.ac.una.concurrentconcertbookingsystem.simulation > ConcurrentReservationSimulation.java`
- Ejecutar `Run File` (`Shift+F6`).
- Resultado esperado:
  En consola se ve competencia entre hilos, una compra exitosa, una expiracion automatica y el estado final de la zona.
- Importante:
  Los nombres `Ana`, `Luis`, `Marta` y `Pedro` no vienen de `usuarios.json`.
- Importante:
  En la simulacion son actores de prueba creados a mano para forzar casos concurrentes sobre el motor de reservas.

## Que demostrar al exponer
- Cada solicitud se atiende concurrentemente.
- Dos hilos no pueden reservar el mismo asiento.
- Hay exclusion mutua sobre asientos y zona.
- El semaforo por zona se mantiene consistente con la matriz.
- Las reservas temporales expiran y liberan asientos.
- La bitacora concurrente registra reservas, compras, cancelaciones y expiraciones.

## Evidencia rapida para mostrar
- Ventana 1 reserva `A1`.
- Ventana 2 falla al intentar `A1`.
- Ventana 1 compra o deja expirar.
- El dashboard cambia en tiempo real.
- La bitacora refleja exactamente lo ocurrido.

## Como defender la simulacion
- La simulacion no reemplaza la aplicacion real.
- La simulacion es una prueba tecnica controlada del motor concurrente.
- Usa la misma logica real de reservas del sistema, a traves de `ReservationManager`.
- Usa hilos reales y fuerza competencia por el mismo recurso.
- Los nombres de los actores en la simulacion solo identifican solicitudes concurrentes; no representan usuarios persistidos.
- Lo que esta prefijado es el caso de prueba, no el resultado.
- Si se cambian los asientos, el orden o el TTL, cambia el comportamiento observado.

## Frase corta para explicar en el video
- "La aplicacion real demuestra el flujo cliente-servidor con interfaz y persistencia."
- "La simulacion demuestra de forma controlada la logica de concurrencia, sincronizacion y expiracion por TTL."
