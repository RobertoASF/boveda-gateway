package cl.boveda.gateway.filtro;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * Asigna un identificador a cada petición y lo propaga a los microservicios y a la respuesta,
 * para seguir una misma operación en los logs de todos los servicios.
 */
@Component
public class CorrelacionFiltro implements GlobalFilter, Ordered {

    public static final String CABECERA = "X-Correlacion-Id";
    private static final Logger LOG = LoggerFactory.getLogger(CorrelacionFiltro.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String recibido = exchange.getRequest().getHeaders().getFirst(CABECERA);
        String id = recibido == null || recibido.isBlank() ? UUID.randomUUID().toString() : recibido;
        ServerHttpRequest peticion = exchange.getRequest().mutate().header(CABECERA, id).build();
        exchange.getResponse().getHeaders().set(CABECERA, id);
        long inicio = System.currentTimeMillis();
        return chain.filter(exchange.mutate().request(peticion).build())
            .doFinally(senal -> LOG.info("{} {} {} -> {} en {} ms", id, peticion.getMethod(), peticion.getPath(),
                exchange.getResponse().getStatusCode(), System.currentTimeMillis() - inicio));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
