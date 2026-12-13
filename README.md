# Sistema Punto de Venta

Sistema de punto de venta de Medina Systems: una **central** (dueña de catálogos, precios, usuarios y organización) y varias **tiendas** (la operación diaria de cada sucursal), que siguen vendiendo sin internet y se sincronizan con la central. El plan completo (requerimientos, arquitectura, modelo de datos, API y MVP) está en [docs/plan.md](docs/plan.md).

## Arquitectura

- **Un solo backend con dos perfiles:** el mismo proyecto Spring Boot corre como `central` o como `store`. En la tienda, los datos maestros son de solo lectura y llegan por sincronización. La tienda siempre inicia la comunicación con la central.
- **Monolito modular:** el backend está dividido en módulos (`security`, `organization`, `audit`, `catalog`, `pricing`, `customer`, `cash`, `sales`, `inventory`, `sync`), cada uno con capas `web`, `application`, `domain` e `infrastructure`.
- **Una web por nodo:** la central y cada tienda sirven su propia web Angular, que solo llama a la API de su mismo nodo.

Todo vive en este repositorio (monorepo):

| Carpeta | Contenido |
|---------|-----------|
| `backend/` | API Spring Boot y sus pruebas unitarias y de integración |
| `frontend/` | Web Angular y sus pruebas unitarias (ver [frontend/README.md](frontend/README.md)) |
| `e2e/` | Pruebas de extremo a extremo (Playwright) del sistema completo |
| `docs/` | Plan y documentación |
| raíz | `docker-compose.yml`, `Vagrantfile`, `.env.example` y `scripts/` del entorno |

**Por qué un solo repositorio:** hasta el 13 de diciembre de 2026 el frontend estaba en otro repositorio (`pointOfSales-frontend`, archivado). Las pruebas de extremo a extremo necesitaban los dos clonados uno al lado del otro y probaban la combinación que hubiera en cada carpeta. Juntos, cada commit tiene el backend y la web que van juntos, y las pruebas E2E se corren con un solo comando sobre esa misma versión. Se conservó el historial de los dos.

## Tecnologías

| Parte | Tecnologías |
|-------|-------------|
| Backend | Java 25, Spring Boot 4.1, Spring Modulith, Spring Security (JWT), Spring Data JPA, PostgreSQL 17, Flyway, MapStruct, springdoc-openapi |
| Frontend | Angular 22 (standalone, signals, zoneless), TypeScript, Bootstrap 5.3, ng-bootstrap |
| Pruebas | JUnit 5, Testcontainers, ArchUnit, JaCoCo, Vitest, Playwright |
| Entorno | Docker y Docker Compose, Vagrant (Ubuntu), GitHub Actions |

## Dependencias

Para levantar y probar todo con la máquina virtual (lo necesario):

| Programa | Para qué |
|----------|----------|
| Git (con Git Bash) | Clonar el repositorio y correr los comandos |
| VirtualBox | La máquina virtual |
| Vagrant | Crear la máquina virtual; adentro instala Docker y todo lo demás solo |

Solo si quieres compilar o correr partes fuera de la máquina virtual:

| Programa | Para qué |
|----------|----------|
| JDK 25 | Compilar y probar el backend con `./mvnw` |
| Docker Desktop | Pruebas de integración del backend (Testcontainers) |
| Node 22.12 o superior | La web con `npm start` y sus pruebas con `npm test` |

## Cómo ejecutarlo

Todos los comandos son desde Git Bash, en la carpeta del repositorio.

```bash
vagrant up                      # crea la máquina virtual (la primera vez) y levanta central, tiendas y webs
vagrant halt                    # apaga la máquina virtual
vagrant reload --provision      # reinicia y vuelve a construir (después de cambiar el Vagrantfile)
vagrant destroy -f              # borra la máquina virtual
vagrant ssh                     # entra a la máquina virtual (el repositorio está en /vagrant)
```

La primera vez tarda varios minutos. Cuando termina:

| Nodo     | Web                   | API y Swagger                                  |
|----------|-----------------------|------------------------------------------------|
| Central  | http://192.168.56.10  | http://192.168.56.10:8080/swagger-ui.html      |
| Tienda 1 | http://192.168.56.11  | http://192.168.56.11:8080/swagger-ui.html      |
| Tienda 2 | http://192.168.56.12  | http://192.168.56.12:8080/swagger-ui.html      |

Se entra con el usuario `admin` y, en local, la contraseña `Admin.Local.2026` (de `.env.example`); el sistema pide cambiarla en el primer ingreso. Las tiendas se conectan cuando el administrador aprueba su solicitud en la central (**Solicitudes de tiendas**).

Dentro de la máquina virtual (`vagrant ssh`, luego `cd /vagrant`):

```bash
docker compose ps                        # estado de los contenedores
docker compose logs -f central-api       # log de la central (store1-api, store2-api para las tiendas)
scripts/reset.sh                         # borra las bases y levanta todo de nuevo (pide confirmación)
scripts/simulate-outage.sh store1 down   # corta el internet de la tienda 1 ("up" lo devuelve)
```

Fuera de la máquina virtual, para desarrollar:

```bash
cd frontend && npm install && npm start    # web en http://localhost:4200, contra la central de la máquina virtual
cd backend && ./mvnw verify                # compila el backend y corre sus pruebas (necesita Docker Desktop)
```

## Pruebas

En la máquina virtual, igual que el CI (desde Git Bash, en la carpeta del repositorio):

```bash
vagrant ssh -c "cd /vagrant/backend && scripts/run-tests.sh"        # backend: unitarias e integración
vagrant ssh -c "cd /vagrant/backend && scripts/run-tests.sh unit"   # backend: solo unitarias
vagrant ssh -c "cd /vagrant/frontend && scripts/run-tests.sh"       # frontend: unitarias
vagrant ssh -c "cd /vagrant && scripts/run-e2e.sh"                  # extremo a extremo, con bases limpias
```

En el CI hay un workflow por parte (`Backend`, `Frontend`), que corre solo si cambió su carpeta, y `E2E`, que corre con cualquier cambio del sistema.

## Documentación

- [docs/entorno.md](docs/entorno.md): administrador, Swagger, colección Hoppscotch, prueba de sincronización y corte de internet, reinicio.
- [docs/modulos.md](docs/modulos.md): referencia de la API ordenada por módulo.
- [docs/plan.md](docs/plan.md): requerimientos, arquitectura, modelo de datos y decisiones.
- [frontend/README.md](frontend/README.md): desarrollo de la web.

## Flujo de trabajo

Nunca se hace push directo a `main`. Cada cambio va en su rama y en un Pull Request hacia `main`, que se une cuando el CI pasa y está revisado. Las reglas completas están en [CLAUDE.md](CLAUDE.md).
