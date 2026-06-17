# Fase III - Despliegue Remoto, Conexion y Pruebas de Carga

## 1. Objetivo de esta entrega
En esta fase se debe demostrar que el sistema de reservas funciona fuera del entorno local, en una arquitectura cliente-servidor real, soportando multiples conexiones concurrentes sin perder consistencia.

Este proyecto ya incluye:

- un servidor TCP que escucha por red
- un cliente JavaFX que se conecta por host y puerto configurables
- simulaciones concurrentes TCP
- un generador de carga para pruebas de estres de la Fase III

## 2. Estado actual del sistema

### Funcion general
El sistema permite:

- autenticacion o registro automatico de usuarios
- consulta de zonas y asientos
- reserva temporal de asientos
- compra de reservas activas
- cancelacion de reservas
- liberacion automatica por expiracion de TTL
- liberacion de reserva cuando el cliente cierra correctamente

### Arquitectura

- `server`: expone el servicio TCP y administra la concurrencia
- `client`: interfaz JavaFX para usuarios finales
- `server/data`: persistencia de usuarios, zonas, reservas y bitacora

## 3. Datos tecnicos clave para la defensa

### Conexion TCP por defecto

- Host de escucha del servidor: `0.0.0.0`
- Puerto por defecto: `5050`
- Host por defecto del cliente: `127.0.0.1`

### Aclaracion importante para la revision

- Si cliente y servidor corren en la misma computadora, el cliente puede usar `127.0.0.1`.
- Esto aplica en cualquier equipo, incluyendo la computadora de la profesora, siempre que servidor y cliente se ejecuten en esa misma maquina.
- Si el cliente corre en una computadora distinta al servidor, entonces `127.0.0.1` ya no sirve y debe usarse la IP real o el dominio del servidor.

### Configuracion para despliegue remoto
El sistema permite cambiar host y puerto sin modificar codigo.

Variables de entorno soportadas:

```text
Servidor:
CONCERT_SERVER_BIND_HOST=0.0.0.0
CONCERT_SERVER_PORT=5050

Cliente:
CONCERT_SERVER_HOST=IP_O_DOMINIO_DEL_SERVIDOR
CONCERT_SERVER_PORT=5050
```

Propiedades Java equivalentes:

```text
Servidor:
-Dconcert.server.bindHost=0.0.0.0
-Dconcert.server.port=5050

Cliente:
-Dconcert.server.host=IP_O_DOMINIO_DEL_SERVIDOR
-Dconcert.server.port=5050
```

## 4. Evidencia de que el proyecto soporta Fase III

### Servidor remoto sin interfaz
El proyecto incluye un launcher de consola para correr el servidor en una maquina remota sin JavaFX visible:

- [ServerConsoleLauncher.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/ServerConsoleLauncher.java)

Ademas, el `server/pom.xml` ya fue ajustado para generar un `.jar` ejecutable de consola:

- `server/target/concert-booking-server-1.0-console.jar`

### Control de concurrencia real
El servidor procesa cada conexion TCP en un hilo del pool:

- [ConcertBookingServer.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/network/ConcertBookingServer.java)

Esto permite atender varios clientes al mismo tiempo mientras la logica de reservas protege los recursos compartidos.

### Pruebas concurrentes incluidas
Ya existen dos pruebas especialmente utiles para defensa:

- [TcpConcurrencySimulation.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpConcurrencySimulation.java)
- [TcpLoadGenerator.java](/c:/Projects/concert_booking_concurrency_simulation/ConcurrentConcertBookingSystem/server/src/main/java/cr/ac/una/concurrentconcertbookingsystem/simulation/TcpLoadGenerator.java)

## 5. Como desplegar el servidor remoto

### Requisitos

- JDK 21 o superior compatible
- Maven 3.9.x o superior para compilar
- acceso de red al puerto configurado
- abrir el puerto `5050` en firewall o grupo de seguridad

### Compilacion
Desde la carpeta raiz del proyecto:

```powershell
mvn -f server/pom.xml clean package
mvn -f client/pom.xml clean package
```

### Archivos a entregar o subir

```text
EntregaFaseIII/
  server/
    concert-booking-server-1.0-console.jar
    data/
  client/
    concert-booking-client-1.0-all.jar
```

### Ejecucion del servidor remoto
En la maquina servidora:

```powershell
$env:CONCERT_SERVER_BIND_HOST="0.0.0.0"
$env:CONCERT_SERVER_PORT="5050"
java -jar concert-booking-server-1.0-console.jar
```

Resultado esperado en consola:

```text
[SERVER-CONSOLE] Servidor TCP activo.
[SERVER-CONSOLE] Escuchando en 0.0.0.0:5050
[SERVER-CONSOLE] Los clientes remotos deben usar la IP del equipo servidor.
```

## 6. Instrucciones de conexion para el cliente

### Caso 1: cliente y servidor en la misma computadora
Si la revision se hace en una sola computadora, primero se ejecuta el servidor y luego el cliente puede conectarse con:

```text
Host: 127.0.0.1
Puerto: 5050
```

En este caso `127.0.0.1` significa "esta misma computadora".

### Opcion recomendada: configurar por variable de entorno
En cada computadora cliente:

```powershell
$env:CONCERT_SERVER_HOST="IP_O_DOMINIO_DEL_SERVIDOR"
$env:CONCERT_SERVER_PORT="5050"
java -jar concert-booking-client-1.0-all.jar
```

### Opcion por propiedades Java

```powershell
java -Dconcert.server.host=IP_O_DOMINIO_DEL_SERVIDOR -Dconcert.server.port=5050 -jar concert-booking-client-1.0-all.jar
```

### Guia corta para entregar

```text
Instrucciones de conexion

1. Si servidor y cliente corren en la misma computadora, usar 127.0.0.1.
2. Si servidor y cliente corren en computadoras distintas, usar la IP o dominio real del servidor.
3. Configurar el puerto del servidor.
4. Ejecutar el archivo concert-booking-client-1.0-all.jar.
5. Iniciar sesion con un usuario existente o escribir uno nuevo para registrarlo.
6. Realizar reservas, compras o cancelaciones normalmente.
```

### Requisitos para el usuario final

- conexion a Internet o a la red donde se encuentre el servidor
- Java instalado
- acceso al puerto configurado
- ejecutar el cliente desde una maquina distinta al servidor para la demostracion formal

## 7. Texto listo para completar con sus datos reales

Usa este bloque en el informe final:

```text
Servidor desplegado

El servidor del sistema se encuentra ejecutandose en:
- IP o dominio: ______________________
- Puerto: ______________________
- Sistema operativo del servidor: ______________________
- Fecha de despliegue: ______________________

Los clientes pueden conectarse desde otras computadoras utilizando dicha direccion y puerto, sin necesidad de ejecutar el servidor localmente.
```

## 8. Pruebas recomendadas para la defensa

### Prueba 1: conexion remota basica

1. Iniciar el servidor en la maquina remota.
2. Desde otra computadora, ejecutar el cliente apuntando a la IP del servidor.
3. Verificar que se abra el login y permita autenticacion.

Demuestra:

- comunicacion estable cliente-servidor
- disponibilidad remota del servicio

### Prueba 2: dos clientes intentando el mismo asiento

1. Abrir dos clientes en computadoras distintas.
2. Ingresar con usuarios diferentes.
3. Seleccionar la misma zona y el mismo asiento.
4. Confirmar casi al mismo tiempo.

Resultado esperado:

- solo un cliente logra la reserva
- el otro recibe rechazo
- no existe doble reserva del mismo asiento

Demuestra:

- sincronizacion correcta
- integridad de datos
- exclusion mutua sobre recursos compartidos

### Prueba 3: compra concurrente

1. Crear una reserva activa.
2. Lanzar acciones simultaneas de confirmacion.
3. Verificar que una sola compra sea aceptada.

Demuestra:

- ausencia de doble venta
- consistencia bajo concurrencia

### Prueba 4: expiracion y liberacion

1. Reservar asientos.
2. Esperar el TTL sin comprar.
3. Confirmar que los asientos vuelvan a disponibles.

Demuestra:

- estabilidad del ciclo de vida de la reserva
- liberacion automatica sin corrupcion de estado

### Prueba 5: carga concurrente automatica
Con el servidor remoto encendido, ejecutar el generador de carga desde otra maquina:

```powershell
java "-Dconcert.server.host=IP_O_DOMINIO_DEL_SERVIDOR" "-Dconcert.server.port=5050" -cp server/target/classes cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator --requests 50 --workers 50 --zone General --hot-seats 5 --conflict-percentage 70 --mode toggle_and_cancel --arrival-window-millis 0
```

Si prefieren correrlo desde NetBeans o desde clases compiladas del servidor, ese comando sirve como base. El generador produce:

- resumen en consola
- tiempos de respuesta
- conteo de rechazadas, canceladas y compradas
- auditoria de doble venta
- archivo CSV con evidencia

## 9. Tabla lista para registrar resultados

Completa esta tabla con la evidencia real obtenida:

| Prueba | Cantidad de clientes | Entorno | Resultado | Observacion |
| --- | ---: | --- | --- | --- |
| Conexion remota inicial | 1 | Cliente remoto -> servidor remoto | Pendiente | Verificar login y carga inicial |
| Competencia por un asiento | 2 | 2 clientes remotos | Pendiente | Solo uno debe reservar el mismo asiento |
| Reserva y compra concurrente | 3 | 3 clientes remotos | Pendiente | No debe existir doble venta |
| Carga automatica | 10 | Generador TCP | Pendiente | Medir estabilidad del servidor |
| Carga automatica | 25 | Generador TCP | Pendiente | Revisar tiempo de respuesta |
| Carga automatica | 50 | Generador TCP | Pendiente | Revisar consistencia y logs |

## 10. Evidencias que deberian capturar

- consola del servidor remoto mostrando host y puerto
- cliente conectado desde otra maquina
- dos clientes abiertos simultaneamente
- intento concurrente sobre el mismo asiento
- logs o bitacora del servidor
- resultado del generador de carga
- archivo CSV generado por la prueba de carga

## 11. Que decir en la defensa

### Que hace el sistema
Es un sistema concurrente de reservas para concierto con clientes multiples conectados por TCP a un servidor central que administra asientos, reservas, compras, cancelaciones y liberaciones por expiracion.

### Donde esta desplegado
El servidor fue desplegado en una maquina remota accesible por IP o dominio, escuchando en el puerto configurado para los clientes externos.

### Como se conecta el cliente
El cliente usa la IP o dominio del servidor y el puerto definido. Esa configuracion puede pasarse por variables de entorno o propiedades Java, sin tocar el codigo fuente.

### Que pruebas hicieron

- conexion remota basica
- competencia simultanea por el mismo asiento
- compra concurrente
- liberacion por expiracion
- carga automatica con multiples clientes TCP

### Que resultados deben destacar

- el servidor se mantuvo operativo
- varios clientes pudieron conectarse al mismo tiempo
- no hubo doble reserva ni doble venta
- el estado de los asientos se mantuvo consistente
- la bitacora y los datos conservaron integridad

### Problemas y solucion
Si les preguntan por riesgos tecnicos, una respuesta valida es:

```text
Durante las pruebas concurrentes el principal riesgo era que dos clientes reservaran o compraran el mismo asiento simultaneamente. Esto se controlo centralizando la logica en el servidor, usando manejo concurrente por hilos y validaciones de estado antes de confirmar cada operacion.
```

### Conclusion modelo

```text
Se comprobo que el sistema funciona correctamente en modalidad remota cliente-servidor. El servidor acepto multiples conexiones concurrentes, mantuvo la sincronizacion de los asientos y preservo la integridad de la informacion aun bajo pruebas de competencia y carga.
```

## 12. Resumen corto para entregar

Para cumplir la Fase III este proyecto ya cuenta con:

- despliegue posible en servidor remoto mediante `concert-booking-server-1.0-console.jar`
- cliente configurable para conectarse por IP y puerto
- simulaciones concurrentes TCP
- generador de carga con reporte y auditoria
- persistencia y bitacora para evidenciar estabilidad e integridad

Lo unico que falta completar antes de entregar es:

1. desplegar el servidor en una maquina remota real
2. sustituir `IP_O_DOMINIO_DEL_SERVIDOR` por la direccion real
3. ejecutar las pruebas
4. llenar la tabla de resultados
5. tomar capturas de pantalla o guardar logs
