# Guion de video de exposicion

## Objetivo del video
- Mostrar que el sistema funciona como aplicacion cliente-servidor.
- Mostrar que la logica concurrente evita inconsistencias.
- Mostrar evidencia de sincronizacion, semaforos, TTL y bitacora concurrente.

## Duracion sugerida
- Entre 4 y 6 minutos.

## Orden recomendado del video

## Parte 1: introduccion corta
- "Este proyecto es un sistema concurrente cliente-servidor para reserva y venta de entradas de concierto por zonas."
- "El sistema maneja concurrencia real para evitar que dos usuarios reserven el mismo asiento."
- "La logica importante esta en el servidor, donde se controlan hilos, semaforos, bloqueos y expiracion de reservas."

## Parte 2: mostrar la arquitectura general
- Abrir NetBeans.
- Mostrar el proyecto.
- Señalar estas clases:
  `network/ConcertBookingServer.java`
  `network/ConcertBookingClient.java`
  `service/ReservationManager.java`
  `model/Seat.java`
  `model/Zone.java`
- Decir:
  "La interfaz actua como cliente, envia solicitudes al servidor TCP, y el servidor procesa cada solicitud concurrentemente."

## Parte 3: prueba real en la app
- Ejecutar `Run Project` para abrir la primera instancia.
- Ejecutar `Run Project` otra vez para abrir la segunda instancia.
- Iniciar sesion con `usuario1` y `usuario2`.
- En ambas ventanas ir a la misma zona e intentar reservar el mismo asiento, por ejemplo `A1`.
- Decir:
  "Aqui estamos provocando una condicion de carrera intencional."
- Mostrar que una reserva gana y la otra falla.
- Decir:
  "Esto demuestra exclusion mutua y consistencia del estado."

## Parte 4: compra o cancelacion
- En la ventana que logro reservar, presionar `Comprar`.
- Mostrar que el asiento cambia a vendido.
- Mostrar el panel principal y la bitacora.
- Decir:
  "El estado del asiento, la reserva y los contadores se mantienen consistentes."

## Parte 5: como defender la simulacion
- Abrir `ConcurrentReservationSimulation.java`.
- Decir:
  "Esta simulacion no reemplaza la aplicacion. Es una prueba controlada del motor concurrente."
- Decir:
  "Usa la misma logica real de reservas del sistema, pero con actores de prueba y TTL corto para observar el comportamiento rapido."
- Aclarar:
  "Los nombres Ana, Luis, Marta y Pedro no vienen de los JSON. Son nombres de prueba para identificar solicitudes concurrentes."

## Parte 6: ejecutar la simulacion
- Ejecutar `Run File` sobre `ConcurrentReservationSimulation.java`.
- Mostrar la consola.
- Explicar lo que se observa:
  `Ana` y `Luis` compiten por el mismo asiento.
  Solo uno lo consigue.
  `Marta` reserva y compra.
  La reserva de `Ana` expira.
  Luego `Pedro` logra reservar el asiento liberado.
- Decir:
  "Esto demuestra hilos concurrentes, expiracion por TTL y liberacion automatica."

## Parte 7: cierre tecnico
- Decir:
  "El sistema usa bloqueo por asiento, control por zona, semaforo de disponibilidad, tabla de reservas temporales con TTL y bitacora concurrente."
- Decir:
  "Ademas se evita el deadlock al bloquear multiples asientos en orden jerarquico."
- Cerrar con:
  "Con esto demostramos tanto la funcionalidad del sistema completo como la correcta implementacion de concurrencia del lado servidor."

## Puntos clave que no deben faltar
- Cliente-servidor real.
- Solicitudes concurrentes.
- Un mismo asiento no puede reservarse dos veces.
- Semaforo por zona.
- TTL con liberacion automatica.
- Bitacora concurrente.
- Consistencia entre asiento, reserva y disponibilidad.

## Respuesta corta si preguntan por Ana y Luis
- "No son usuarios persistidos del sistema."
- "Son actores de prueba en una simulacion controlada."
- "La simulacion usa la logica real del motor concurrente para demostrar comportamiento bajo contencion."

## Respuesta corta si preguntan por que usar simulacion
- "Porque permite reproducir rapido y de forma controlada casos de carrera, expiracion y competencia por recursos."
- "La app demuestra integracion; la simulacion demuestra la logica concurrente."
