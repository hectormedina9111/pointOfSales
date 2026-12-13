# Guía del entorno local

Detalle de cómo usar el entorno que levanta `vagrant up` (ver el [README](../README.md) para levantarlo). La referencia de la API por módulo está en [modulos.md](modulos.md).

## Entrar como administrador

- Usuario: `admin`.
- **Contraseña en local: `Admin.Local.2026`.** Viene de `.env.example`, que Vagrant copia a `.env`. Solo es para pruebas locales.
- En producción la contraseña inicial no está en ningún archivo: se toma de `POS_ADMIN_INITIAL_PASSWORD` o se genera en el primer arranque y se muestra una sola vez en el log de la central (`docker compose logs central-api`).
- El sistema obliga a cambiarla en el primer ingreso: con `mustChangePassword` en `true`, los demás endpoints responden 403 hasta que se cambie con `POST /api/v1/me/password`. El cambio se puede hacer en la central o en cualquier tienda; ver "Sincronización y corte de internet" para cómo viaja a la central.

## Swagger

La máquina virtual tiene tres IPs privadas, una por nodo: `192.168.56.10` (central), `192.168.56.11` (tienda 1) y `192.168.56.12` (tienda 2), para no ocupar puertos de `localhost`. Si chocan con otra red de tu equipo, se cambian con las variables de entorno `POS_CENTRAL_IP`, `POS_STORE1_IP` y `POS_STORE2_IP` antes de `vagrant up`.

- Central: http://192.168.56.10:8080/swagger-ui.html
- Tienda 1: http://192.168.56.11:8080/swagger-ui.html
- Tienda 2: http://192.168.56.12:8080/swagger-ui.html

Identidad de cada nodo: `GET /api/v1/system/info` (cambiar la IP).

## Colección Hoppscotch

La colección de pruebas está en [docs/api](api/README.md): `pos-api.hoppscotch.json` (109 peticiones en 10 carpetas) y dos entornos, `pos-local.hoppscotch-env.json` (central) y `pos-store1.hoppscotch-env.json` (tienda 1). Importarla y recorrer las carpetas en orden, de la 1 a la 10.

| Carpeta | Qué prueba |
|---|---|
| 1. Sistema | Información del nodo y salud del servicio. |
| 2. Sesión | Login, refresco de token, cambio de contraseña, perfil, menús y privilegios del usuario, logout. |
| 3. Usuarios, roles y privilegios | Altas y cambios de usuarios y roles, y privilegios de un rol (`PUT /roles/{id}/privileges`). |
| 4. Organización | Países, empresa, sucursales y asignación de sucursales a usuarios. |
| 5. Catálogo | Unidades, impuestos, categorías (árbol), productos, servicios y búsquedas por texto, código de barras y SKU. |
| 6. Precios | Listas de mayoreo y VIP, escalas por cantidad, vigencias, precio por sucursal y precio de hoy. |
| 7. Tiendas | Panel de tiendas (central); estado de sincronización y login en la tienda 1 (tienda). |
| 8. Auditoría | Bitácora de cambios, por entidad y por fechas. |
| 9. Caja y ventas | Altas y listado de cajas por sucursal, listado de métodos de pago y, en la tienda, sesiones de caja (apertura, movimientos, resumen y cierre), cotización, esperas, cobros con vuelto y mixto, idempotencia y ticket. |
| 10. Errores de ejemplo | Respuestas de error esperadas (401, 422). Deben fallar a propósito. |

Antes de empezar, pon la contraseña de `admin` en el entorno (`adminPassword`) y ejecuta **2. Sesión → Login**. Después, **2. Sesión → Cambiar contraseña** y actualiza `adminPassword` con la nueva. El token de acceso dura 15 minutos; si una petición responde 401, ejecuta **Refrescar token**.

La colección no cubre todo. Los casos que faltan (por ejemplo, un MANAGER al que se le quita un privilegio, o un precio de 115 con ISV 15 %) están en [docs/plan.md](plan.md), sección "Estado de los criterios (cierre del MVP)".

## Sincronización y corte de internet

Cada 30 segundos (y 15 segundos después del arranque), cada tienda pide a la central los cambios de datos maestros desde la última versión que aplicó. La primera vez carga una copia completa. La tienda siempre llama a la central; la central nunca la llama.

Cada ciclo empieza subiendo a la central lo que la tienda tenía pendiente. Hoy eso son los cambios de contraseña hechos en la tienda (`POST /api/v1/me/password` funciona en la tienda): se aplican en la tienda al momento y se suben a la central, que conserva el cambio más reciente y lo replica a todas las tiendas. Si la central no responde, el ciclo se detiene antes de bajar cambios, para que una contraseña vieja no pise la nueva. El latido informa cuántos envíos quedan pendientes (`pendingUploadCount`), y el panel de tiendas (`GET /api/v1/store-nodes`) lo muestra.

Prueba de corte (con el entorno levantado):

1. Desconecta la tienda 2 de la red de la central: `scripts/simulate-outage.sh store2 down`. La tienda sigue funcionando con sus datos.
2. En la central, cambia el precio de un producto (carpeta 5, "Actualizar producto").
3. En la tienda 1, `GET /api/v1/products/{id}/price` muestra el precio nuevo en menos de un minuto. En la tienda 2 sigue el precio anterior.
4. En el panel de la central (`GET /api/v1/store-nodes`), la tienda 2 aparece como `OUT_OF_SYNC` con `pendingChanges` mayor que cero, después de dos minutos sin latido.
5. Reconéctala: `scripts/simulate-outage.sh store2 up`. En el siguiente ciclo aplica el cambio y `pendingChanges` vuelve a cero.

Se puede usar `store1` en lugar de `store2`. Para ver el estado de una tienda: `GET /api/v1/sync/status` en su puerto, o el log de su contenedor.

## Reiniciar desde cero

```bash
scripts/reset.sh
```

Borra las bases de datos de la central y de las tiendas (volúmenes) y levanta de nuevo el entorno. Pide confirmación.
