# boveda-gateway

API Gateway de Bóveda Mítica con Spring Cloud Gateway (WebFlux). Es el único punto de entrada del FrontEnd: enruta cada prefijo `/api` a su microservicio, aplica CORS, corta los servicios caídos con un circuit breaker y agrega un identificador de correlación a cada petición. Puerto 8080.

No lo generé con `boveda-arquetipo` porque no tiene base de datos ni capas de negocio: es un proyecto reactivo sin JPA.

## Rutas

| Prefijo | Microservicio | Variable |
| --- | --- | --- |
| `/api/auth/**`, `/api/usuarios/**`, `/api/roles/**` | ms-usuarios (8081) | `USUARIOS_URL` |
| `/api/productos/**`, `/api/ediciones/**` | ms-catalogo (8082) | `CATALOGO_URL` |
| `/api/pedidos/**` | ms-pedidos (8083) | `PEDIDOS_URL` |
| `/api/foro/**` | ms-foro (8084) | `FORO_URL` |
| `/api/moderacion/**` | ms-moderacion (8085) | `MODERACION_URL` |

Los endpoints `/interno/**` de catálogo y foro no tienen ruta: desde afuera responden 404. Además, el gateway elimina la cabecera `X-Clave-Interna` de toda petición entrante, para que nadie pueda hacerse pasar por otro microservicio.

La autenticación la valida cada microservicio con el JWT que emite ms-usuarios. El gateway reenvía la cabecera `Authorization` sin modificarla.

## Resiliencia

Cada ruta tiene un circuit breaker de Resilience4j:

- Se abre si falla el 50% de las últimas 10 llamadas (mínimo 5).
- Queda abierto 20 segundos y luego deja pasar 2 llamadas de prueba.
- El tiempo máximo de espera es 15 segundos, por la latencia de las primeras consultas a Oracle Autonomous.

Con el circuito abierto, o si el servicio no responde, el gateway contesta 503 con el formato común de los microservicios:

```json
{"exito": false, "mensaje": "El servicio de catálogo no está disponible en este momento. Intenta en unos minutos.", "datos": null, "fecha": "..."}
```

Los errores de negocio (400, 401, 403, 404, 409) pasan tal cual al FrontEnd y no abren el circuito.

## Correlación

`CorrelacionFiltro` asigna un `X-Correlacion-Id` (o respeta el que llega), lo envía al microservicio, lo devuelve en la respuesta y registra método, ruta, estado y duración de cada petición.

## CORS

Los orígenes permitidos se configuran con `CORS_ORIGENES` (por defecto `http://localhost,http://localhost:4200,http://localhost:5173`). Solo se permiten las cabeceras `Authorization`, `Content-Type` y `X-Correlacion-Id`.

## Monitoreo

| Ruta | Uso |
| --- | --- |
| `/actuator/health` | Estado del gateway y de los circuit breakers |
| `/actuator/gateway/routes` | Rutas cargadas (solo lectura) |

## Variables de entorno

| Variable | Uso |
| --- | --- |
| `PUERTO` | Puerto HTTP (8080) |
| `USUARIOS_URL`, `CATALOGO_URL`, `PEDIDOS_URL`, `FORO_URL`, `MODERACION_URL` | URL de cada microservicio (`http://ms-usuarios:8081` en Docker) |
| `CORS_ORIGENES` | Orígenes del FrontEnd separados por coma |

## Pruebas y cobertura

```bash
mvn verify
```

Las pruebas levantan el gateway real contra un servidor HTTP simulado y comprueban el enrutamiento de cada prefijo, la eliminación de `X-Clave-Interna`, el bloqueo de `/interno`, el preflight CORS, la propagación del id de correlación y la respuesta de respaldo con un servicio caído. JaCoCo falla el build bajo 80% de líneas.

```bash
mvn verify sonar:sonar -Dsonar.token=TU_TOKEN
```

## Docker

```bash
docker build -t boveda-gateway .
docker run -p 8080:8080 -e CATALOGO_URL=http://host.docker.internal:8082 boveda-gateway
```
