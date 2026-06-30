# Demo Javalin — Polling · Server-Sent Events · WebSocket

Proyecto **didáctico** que compara, con código mínimo y comentado, las tres formas
clásicas de comunicación cliente/servidor en la web:

| Técnica | Dirección | Conexión | Cuándo usarla |
|---|---|---|---|
| **Polling (Ajax)** | cliente → servidor (pregunta repetida) | una petición HTTP nueva cada vez | datos esporádicos, lo más simple de implementar |
| **Server-Sent Events (SSE)** | servidor → cliente | una conexión HTTP que queda abierta | notificaciones / *feeds* en una sola dirección |
| **WebSocket** | cliente ↔ servidor (full-duplex) | un socket TCP persistente | chat, juegos, baja latencia bidireccional |

Es el complemento práctico del módulo teórico **«WebSocket: comunicación full-duplex en la Web»**.

---

## Tecnologías

| | Versión |
|---|---|
| Java | **25** (LTS) |
| [Javalin](https://javalin.io) | **7.2.2** (sobre Jetty 12) |
| Gradle | **9.6.1** (wrapper incluido, sintaxis Groovy) |
| [j2html](https://j2html.com) | 1.6.0 (HTML desde Java) |
| Empaquetado | `com.gradleup.shadow` (fat JAR) |
| Contenedor | Docker (imagen multi-etapa) |

---

## Cómo ejecutar

### Opción A — Con Gradle (local)

Requiere tener instalado un **JDK 25**. El wrapper se encarga de descargar Gradle.

```bash
# Ejecutar en modo desarrollo
./gradlew run

# …o generar el fat JAR y ejecutarlo
./gradlew shadowJar
java -jar build/libs/app.jar
```

### Opción B — Con Docker (no necesitas Java instalado)

```bash
# Construir y levantar con docker compose
docker compose up --build

# …o a mano
docker build -t javalin-websocket .
docker run --rm -p 7000:7000 javalin-websocket
```

Luego abre **<http://localhost:7000>** en el navegador.

> El puerto se puede cambiar con la variable de entorno `PORT`
> (p. ej. `PORT=8080 java -jar build/libs/app.jar`).

---

## Qué probar

Abre <http://localhost:7000> y sigue los enlaces. **Mantén abiertas las DevTools
del navegador (pestaña Red)** para *ver* la diferencia entre cada técnica.

1. **Polling** (`/ejemploPolling.html`): observa cómo se acumula una petición HTTP
   a `/polling` por segundo, cada una con sus cabeceras.
2. **SSE** (`/ejemploServerSent.html`): una sola conexión `eventsource` permanece
   abierta y el servidor empuja la hora cada segundo.
3. **WebSocket** (`/ejemploWebSocket.html`): ábrelo en **dos pestañas** y escribe;
   el mensaje viaja al servidor y este lo reenvía (*broadcast*) a todos. También
   puedes inyectar un mensaje desde el servidor visitando
   `/enviarMensaje?mensaje=Hola`.

---

## Mapa de endpoints

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/` | Página de inicio con los enlaces a los ejemplos |
| GET | `/polling` | Devuelve la hora del servidor (lo consume el ejemplo de polling) |
| GET | `/enviarMensaje?mensaje=...` | Inyecta un mensaje al *broadcast* de WebSocket |
| WS  | `/mensajeServidor` | Canal WebSocket full-duplex (chat con *broadcast*) |
| SSE | `/evento-servidor` | Flujo de eventos servidor → cliente (un `ping` por segundo) |
| GET | `/rutas` | Listado de todas las rutas registradas (plugin Route Overview) |

---

## Estructura del proyecto

```
.
├── build.gradle                 # Dependencias y empaquetado (Groovy)
├── Dockerfile                   # Imagen multi-etapa (build + runtime)
├── docker-compose.yml           # Atajo: docker compose up --build
└── src/main/
    ├── java/edu/pucmm/eict/jws/
    │   └── Main.java            # Servidor: rutas HTTP, WebSocket y SSE
    └── resources/publico/       # Archivos estáticos servidos en "/"
        ├── ejemploPolling.html
        ├── ejemploServerSent.html
        └── ejemploWebSocket.html
```

---

## Notas para estudiantes

- **Javalin 7 cambió la API**: ahora *todas* las rutas (`get`, `ws`, `sse`) se
  declaran dentro del bloque `Javalin.create(config -> { config.routes... })` y
  **no se pueden añadir rutas después de `.start()`**. Mira `Main.java` para el patrón.
- En WebSocket guardamos el objeto **`WsContext`** de cada cliente (no la `Session`
  de Jetty) porque ofrece el cómodo método `ctx.send(...)` para responder o difundir.
- El cliente WebSocket (`ejemploWebSocket.html`) usa **JavaScript moderno**:
  `addEventListener`, esquema `ws`/`wss` dinámico, **reconexión con *backoff*
  exponencial** y **heartbeat**. Son los patrones recomendados en producción.
- SSE solo se activa si el cliente envía la cabecera `Accept: text/event-stream`
  (la API `EventSource` del navegador la manda automáticamente).
- El servidor **ignora** los mensajes de control `{"type":"ping"}` del heartbeat
  para no reenviarlos al chat: un buen ejemplo de *mensajes de control vs. contenido*.

---

## Ejercicios sugeridos

1. Añade un campo "nombre de usuario" y haz que cada mensaje del chat se muestre
   como `usuario: mensaje`.
2. Mide en las DevTools los bytes transferidos por polling vs. WebSocket durante
   2 minutos y compara.
3. Sustituye el `broadcast` de WebSocket por *rooms* (salas): cada cliente se une
   a una sala según un parámetro de ruta `/mensajeServidor/{sala}`.
4. Reemplaza el reloj SSE por notificaciones reales (p. ej. cuando llega un
   "evento" disparado desde otro endpoint).

---

> Material docente — PUCMM, Escuela de Ingeniería en Computación y Telecomunicaciones (EICT).
> Proyecto hermano: [`sparkjava-websocket`](https://github.com/vacax/sparkjava-websocket).
