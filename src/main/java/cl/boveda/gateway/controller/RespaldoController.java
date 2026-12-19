package cl.boveda.gateway.controller;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Respuesta del circuit breaker cuando un microservicio no responde o está caído.
 * Usa el mismo formato {exito, mensaje, datos, fecha} que los microservicios.
 */
@RestController
public class RespaldoController {

    private static final Map<String, String> NOMBRES = Map.of(
        "usuarios", "cuentas",
        "catalogo", "catálogo",
        "pedidos", "pedidos",
        "foro", "foro",
        "moderacion", "moderación");

    @RequestMapping("/respaldo/{servicio}")
    public ResponseEntity<Map<String, Object>> respaldo(@PathVariable String servicio) {
        String nombre = NOMBRES.getOrDefault(servicio, servicio);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("exito", false);
        cuerpo.put("mensaje", "El servicio de " + nombre + " no está disponible en este momento. Intenta en unos minutos.");
        cuerpo.put("datos", null);
        cuerpo.put("fecha", LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(cuerpo);
    }
}
