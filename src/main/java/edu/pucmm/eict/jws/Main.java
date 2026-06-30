package edu.pucmm.eict.jws;

import io.javalin.Javalin;
import io.javalin.http.sse.SseClient;
import io.javalin.http.staticfiles.Location;
import io.javalin.websocket.WsContext;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static j2html.TagCreator.*;

/**
 * Aplicación de demostración de tres técnicas de comunicación cliente/servidor:
 *
 *   1) Polling      -> el cliente pregunta al servidor cada cierto tiempo (HTTP).
 *   2) Server-Sent  -> el servidor "empuja" eventos al cliente (una sola vía).
 *   3) WebSocket    -> canal full-duplex: ambos extremos envían cuando quieren.
 *
 * Está pensada como complemento práctico del módulo de WebSocket. Cada bloque
 * está comentado para que el estudiante relacione el código con la teoría.
 *
 * NOVEDAD Javalin 7: TODAS las rutas (HTTP, WebSocket y SSE) deben declararse
 * DENTRO del bloque de configuración `Javalin.create(config -> { ... })`,
 * usando `config.routes`. Ya no se pueden añadir rutas después de `.start()`.
 */
public class Main {

    /**
     * Repositorio de clientes conectados por WebSocket.
     *
     * En Javalin 7 guardamos el {@link WsContext} (no la Session de Jetty):
     * trae el método cómodo {@code send(...)} y funciona como identificador
     * único de cada conexión. Usamos una cola concurrente porque varias hebras
     * (la de cada conexión y la nuestra) pueden tocar la lista a la vez.
     */
    public static final Queue<WsContext> usuariosConectados = new ConcurrentLinkedQueue<>();

    /** Repositorio de clientes suscritos a Server-Sent Events. */
    public static final Queue<SseClient> listaSseUsuario = new ConcurrentLinkedQueue<>();

    public static void main(String[] args) {
        System.out.println("Iniciando demo Javalin - Polling / SSE / WebSocket");

        Javalin app = Javalin.create(config -> {

            // --- Archivos estáticos (HTML, JS, CSS) servidos desde el classpath ---
            // Quedan disponibles bajo "/", p.ej. /ejemploWebSocket.html
            config.staticFiles.add(staticFiles -> {
                staticFiles.hostedPath = "/";
                staticFiles.directory = "/publico";
                staticFiles.location = Location.CLASSPATH;
            });

            // --- Plugin que lista todas las rutas registradas en /rutas ---
            config.bundledPlugins.enableRouteOverview("/rutas");

            // -----------------------------------------------------------------
            // RUTAS HTTP
            // -----------------------------------------------------------------

            // Página de inicio con los enlaces a cada ejemplo (HTML generado con j2html).
            config.routes.get("/", ctx -> {
                String tramaHtml = html(
                        head(
                                title("Ejemplos de comunicación en tiempo real"),
                                meta().attr("charset", "UTF-8")
                        ),
                        body(
                                h1("Ajax, Server-Sent Events y WebSocket con Javalin"),
                                p("Demostración docente. Abre las DevTools (pestaña Red) para observar el tráfico."),
                                ul(
                                        li(a("Ejemplo Polling (HTTP cada 1s)").withHref("/ejemploPolling.html")),
                                        li(a("Ejemplo Server-Sent Events (servidor -> cliente)").withHref("/ejemploServerSent.html")),
                                        li(a("Ejemplo WebSocket (full-duplex)").withHref("/ejemploWebSocket.html")),
                                        li(a("Ver todas las rutas registradas").withHref("/rutas"))
                                )
                        )
                ).render();
                ctx.html(tramaHtml);
            });

            // Endpoint de POLLING: el cliente lo consulta repetidamente para
            // obtener la hora del servidor. Cada llamada es una petición HTTP
            // independiente (con todo su overhead de cabeceras).
            // Prueba: http://localhost:7000/polling
            config.routes.get("/polling", ctx -> ctx.result(fechaActual()));

            // Permite, desde el navegador, inyectar un mensaje que se reenviará
            // (broadcast) a todos los clientes WebSocket conectados.
            // Prueba: http://localhost:7000/enviarMensaje?mensaje=Hola
            config.routes.get("/enviarMensaje", ctx -> {
                String mensaje = ctx.queryParam("mensaje");
                enviarMensajeAClientesConectados(mensaje, "rojo");
                ctx.result("Enviando mensaje: " + mensaje);
            });

            // -----------------------------------------------------------------
            // WEBSOCKET — canal full-duplex en /mensajeServidor
            // -----------------------------------------------------------------

            // Filtros wsBefore / wsAfter: se ejecutan alrededor de los eventos WS.
            config.routes.wsBefore("/mensajeServidor", ws ->
                    ws.onConnect(ctx -> System.out.println("[wsBefore] nueva conexión: " + ctx.sessionId())));

            config.routes.ws("/mensajeServidor", ws -> {

                // Se dispara una vez, tras completar el handshake (HTTP 101).
                ws.onConnect(ctx -> {
                    ctx.enableAutomaticPings();   // ping/pong de control para mantener viva la conexión
                    usuariosConectados.add(ctx);
                    System.out.println("Conexión iniciada - " + ctx.sessionId()
                            + " (conectados: " + usuariosConectados.size() + ")");
                });

                // Mensaje de texto recibido desde un cliente.
                ws.onMessage(ctx -> {
                    String mensaje = ctx.message();
                    // Los "latidos" del heartbeat del cliente ({"type":"ping"}) son
                    // mensajes de control: los reconocemos y NO los reenviamos al chat.
                    if (mensaje.contains("\"type\":\"ping\"")) {
                        return;
                    }
                    System.out.println("Mensaje de " + ctx.sessionId() + ": " + mensaje);
                    // Reenviamos (broadcast) a todos los conectados, incluido el emisor.
                    enviarMensajeAClientesConectados(mensaje, "azul");
                });

                // Mensaje binario (ArrayBuffer/Blob desde el navegador).
                ws.onBinaryMessage(ctx ->
                        System.out.println("Binario de " + ctx.sessionId() + ": " + ctx.data().remaining() + " bytes"));

                // El cliente cerró la conexión (o se perdió).
                ws.onClose(ctx -> {
                    usuariosConectados.remove(ctx);
                    System.out.println("Conexión cerrada - " + ctx.sessionId()
                            + " código=" + ctx.status() + " (conectados: " + usuariosConectados.size() + ")");
                });

                ws.onError(ctx -> System.out.println("Error en el WebSocket: " + ctx.error()));
            });

            config.routes.wsAfter("/mensajeServidor", ws ->
                    ws.onMessage(ctx -> System.out.println("[wsAfter] mensaje procesado de " + ctx.sessionId())));

            // -----------------------------------------------------------------
            // SERVER-SENT EVENTS — flujo servidor -> cliente en /evento-servidor
            // -----------------------------------------------------------------
            config.routes.sse("/evento-servidor", sseClient -> {
                System.out.println("Nuevo cliente SSE conectado");
                sseClient.keepAlive();                       // mantener la conexión abierta
                sseClient.sendEvent("conectado", "Conectado al flujo de eventos");
                listaSseUsuario.add(sseClient);
                sseClient.onClose(() -> listaSseUsuario.remove(sseClient));
            });

        }).start(puertoServidor());

        // Hebra que cada segundo envía la hora a todos los clientes SSE.
        // Usamos un ScheduledExecutorService (en lugar de Thread + sleep) por ser
        // la forma idiomática y porque se apaga limpiamente al cerrar la app.
        ScheduledExecutorService planificador = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread hilo = new Thread(runnable, "sse-emisor");
            hilo.setDaemon(true);   // no impide que la JVM termine
            return hilo;
        });
        planificador.scheduleAtFixedRate(
                () -> listaSseUsuario.forEach(cliente -> cliente.sendEvent("ping", fechaActual())),
                1, 1, TimeUnit.SECONDS);

        // Cierre ordenado al detener la aplicación (Ctrl+C / docker stop).
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            planificador.shutdownNow();
            app.stop();
        }));
    }

    /**
     * Envía un mensaje HTML a todos los clientes conectados por WebSocket.
     * El texto se envuelve en un &lt;p&gt; con una clase de color para que el
     * navegador pueda darle estilo. Ver uso de j2html: https://j2html.com
     */
    public static void enviarMensajeAClientesConectados(String mensaje, String color) {
        if (mensaje == null) {
            return;
        }
        String html = p(mensaje).withClass(color).render();
        usuariosConectados.forEach(ctx -> ctx.send(html));
    }

    /** Fecha y hora actual del servidor, formateada para mostrarse al cliente. */
    private static String fechaActual() {
        return new SimpleDateFormat("dd-MM-yyyy HH:mm:ss").format(new Date());
    }

    /**
     * Puerto en el que escucha el servidor. Se toma de la variable de entorno
     * PORT (útil en Docker o plataformas cloud) y, si no existe, usa 7000.
     */
    private static int puertoServidor() {
        String port = System.getenv("PORT");
        return (port != null) ? Integer.parseInt(port) : 7000;
    }
}
