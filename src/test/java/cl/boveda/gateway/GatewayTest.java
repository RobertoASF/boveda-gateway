package cl.boveda.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import cl.boveda.gateway.filtro.CorrelacionFiltro;

/**
 * Levanta el gateway real contra un servidor HTTP simulado que responde con la ruta y las
 * cabeceras recibidas. El servicio de moderación apunta a un puerto cerrado para probar el respaldo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayTest {

    private static HttpServer servicio;
    private final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int puerto;

    @BeforeAll
    static void levantarServicio() throws IOException {
        servicio = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        servicio.createContext("/", GatewayTest::responder);
        servicio.start();
    }

    @AfterAll
    static void detenerServicio() {
        servicio.stop(0);
    }

    @DynamicPropertySource
    static void rutas(DynamicPropertyRegistry registro) {
        String url = "http://localhost:" + servicio.getAddress().getPort();
        registro.add("USUARIOS_URL", () -> url);
        registro.add("CATALOGO_URL", () -> url);
        registro.add("PEDIDOS_URL", () -> url);
        registro.add("FORO_URL", () -> url);
        registro.add("MODERACION_URL", () -> "http://localhost:1");
    }

    private static void responder(HttpExchange intercambio) throws IOException {
        var cabeceras = intercambio.getRequestHeaders();
        String cuerpo = "ruta=" + intercambio.getRequestURI()
            + ";clave=" + cabeceras.getFirst("X-Clave-Interna")
            + ";correlacion=" + cabeceras.getFirst(CorrelacionFiltro.CABECERA);
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        intercambio.sendResponseHeaders(200, bytes.length);
        try (OutputStream salida = intercambio.getResponseBody()) {
            salida.write(bytes);
        }
    }

    private HttpResponse<String> enviar(HttpRequest.Builder peticion) throws Exception {
        return http.send(peticion.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder a(String ruta) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta));
    }

    @ParameterizedTest
    @CsvSource({
        "/api/auth/login", "/api/usuarios/me", "/api/roles", "/api/productos?edicion=IMPERIO",
        "/api/ediciones", "/api/pedidos/mios", "/api/foro/temas/1"
    })
    void enrutaCadaPrefijoAlMicroservicio(String ruta) throws Exception {
        var respuesta = enviar(a(ruta).GET());

        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body()).startsWith("ruta=" + ruta + ";");
    }

    @Test
    void eliminaLaClaveInternaQueVieneDeAfuera() throws Exception {
        var respuesta = enviar(a("/api/productos").header("X-Clave-Interna", "intento").GET());

        assertThat(respuesta.body()).contains("clave=null");
    }

    @Test
    void generaOPropagaElIdDeCorrelacion() throws Exception {
        var generada = enviar(a("/api/ediciones").GET());
        String id = generada.headers().firstValue(CorrelacionFiltro.CABECERA).orElseThrow();
        assertThat(generada.body()).contains("correlacion=" + id);

        var propagada = enviar(a("/api/ediciones").header(CorrelacionFiltro.CABECERA, "abc-123").GET());
        assertThat(propagada.headers().firstValue(CorrelacionFiltro.CABECERA)).hasValue("abc-123");
        assertThat(propagada.body()).contains("correlacion=abc-123");
    }

    @Test
    void noPublicaLosEndpointsInternos() throws Exception {
        assertThat(enviar(a("/interno/productos/reservar").POST(HttpRequest.BodyPublishers.noBody())).statusCode())
            .isEqualTo(404);
        assertThat(enviar(a("/interno/foro/restricciones/3").DELETE()).statusCode()).isEqualTo(404);
    }

    @Test
    void respondeElPreflightCorsSoloAOrigenesPermitidos() throws Exception {
        var permitido = enviar(a("/api/productos").method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "http://localhost:5173")
            .header("Access-Control-Request-Method", "POST"));
        assertThat(permitido.statusCode()).isEqualTo(200);
        assertThat(permitido.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");

        var rechazado = enviar(a("/api/productos").method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "http://sitio-externo.com")
            .header("Access-Control-Request-Method", "POST"));
        assertThat(rechazado.statusCode()).isEqualTo(403);
    }

    @Test
    void siUnServicioEstaCaidoRespondeElRespaldo() throws Exception {
        var respuesta = enviar(a("/api/moderacion/normas").GET());

        assertThat(respuesta.statusCode()).isEqualTo(503);
        assertThat(respuesta.body()).contains("\"exito\":false").contains("moderación no está disponible");
    }

    @Test
    void elRespaldoUsaElNombreRecibidoSiNoLoConoce() throws Exception {
        assertThat(enviar(a("/respaldo/otro").GET()).body()).contains("servicio de otro no");
    }

    @Test
    void exponeLaSaludYLasRutas() throws Exception {
        assertThat(enviar(a("/actuator/health").GET()).statusCode()).isEqualTo(200);
        assertThat(enviar(a("/actuator/gateway/routes").GET()).body()).contains("usuarios", "moderacion");
    }
}
