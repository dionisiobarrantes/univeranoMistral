# Chatbot web en Java con tu agente de Mistral Studio (RAG sobre tus documentos)

Chatbot web hecho en Java 17+ (sin dependencias externas) que responde usando el
agente **`univerano-agent`**, desplegado en Mistral Cloud (carpeta [`agent/`](agent/)),
que a su vez busca en tus documentos de la library **mIADocs** vía RAG
(herramienta alojada `document_library`).

Flujo:

```
Navegador ──► POST /api/chat ──► MistralClient ──► API REST de sesiones de Mistral
                                                    (POST /v2/agents/sessions,
                                                     /sessions/{id}/turn/start,
                                                     /events/history)
                                                       │
                                                       ▼
                                            univerano-agent (Agents SDK, despliegue
                                            gestionado) ──► document_library ──► mIADocs
```

**Memoria**: cada conversación lleva un `conversationId` que el servidor mapea a una
sesión durable del agente. Las preguntas de seguimiento recuerdan el hilo sin volver
a explicarlo. La sesión caduca a las 4 h de inactividad (24 h totales). El mapeo se
guarda en memoria: si reinicias el servidor, las conversaciones antiguas no continúan
(en producción, persiste el mapeo conversationId → sessionId en base de datos).

El proyecto está pensado para abrirse directamente en **IntelliJ IDEA**.

## Requisitos

- **JDK 17 o superior** (Project SDK en IntelliJ: File → Project Structure → Project → SDK 17+; vale cualquier JDK posterior, el `pom.xml` compila con `release 17`)
- **IntelliJ IDEA** (Community o Ultimate)
- **Maven 3.9+** (solo para generar el WAR del servidor)
- Una cuenta en [console.mistral.ai](https://console.mistral.ai) con una **API key**
- El **agente desplegado** en Mistral Cloud (ver [agent/README.md](agent/README.md))
- Tus documentos en la **library mIADocs**, compartida con el workspace (nivel Viewer)
  para que la pueda leer la identidad del despliegue
- **Payara 6** (Jakarta EE 10) si lo despliegas en servidor de aplicaciones

## Paso 1: Crear la API key de Mistral

1. Entra en [console.mistral.ai](https://console.mistral.ai) → tu workspace → **API keys** → **Create API key**.
2. Copia la clave. **Nunca la pongas en el código ni la subas a Git.**
   Este proyecto solo la lee de la variable de entorno `MISTRAL_API_KEY`.

## Paso 2: Desplegar el agente (una sola vez)

Sigue [agent/README.md](agent/README.md): el agente se construye desde este mismo
repo con `mistral agents deploy` y queda disponible con el nombre `univerano-agent`.
Necesitas la Mistral GitHub App instalada en el repo y plan pay-as-you-go o Enterprise.

También puedes probarlo sin la app Java, desde Vibe:

```bash
mistral agents chat univerano-agent
```

## Paso 3: Abrir el proyecto en IntelliJ IDEA

1. En IntelliJ: **File → Open...** y selecciona la carpeta del repo.
   IntelliJ detectará el `pom.xml` y lo importará como proyecto Maven
   (no hay ninguna dependencia externa que descargar: solo usa el JDK).
2. Verifica el SDK: **File → Project Structure → Project** → SDK = 17 (o superior), Language level = 17.

## Paso 4: Configurar la Run Configuration con tus variables

En la configuración de `Main`, en **Environment variables** añade:

```
MISTRAL_API_KEY=tu_api_key_de_mistral
MISTRAL_AGENT_NAME=univerano-agent     (si lo despliegas con otro nombre)
```

Opcionales:

```
MISTRAL_BASE_URL=https://api.mistral.ai
PORT=8080
```

## Paso 5: Ejecutar

1. **Run 'Main'** (▶). En la consola verás:

   ```
   Chatbot con Mistral (agente en Studio) arrancado
   Abre en tu navegador: http://localhost:8080
   Agente: univerano-agent (despliegue gestionado en Mistral Cloud)
   ```

2. Abre [http://localhost:8080](http://localhost:8080) y chatea. El servidor solo escucha en
   `127.0.0.1` (tu máquina local). La primera respuesta tarda más (crea la sesión);
   las siguientes son más rápidas.

## Cómo funciona por dentro

| Archivo | Qué hace |
|---|---|
| `Main.java` | **Solo modo local**: arranca el servidor web en el puerto configurado |
| `config/AppConfig.java` | Lee la configuración de variables de entorno (`System.getenv`) |
| `mistral/MistralClient.java` | Cliente de la API REST de sesiones: abre una sesión del agente por conversación, inicia un turno por mensaje y lee la respuesta de los eventos (`turn_terminated`) |
| `web/ChatServer.java` | **Solo modo local**: servidor HTTP (solo localhost) con `GET /`, `GET /api/health` y `POST /api/chat` |
| `web/MistralContextListener.java` | **Modo WAR**: al arrancar la aplicación en Payara crea el `MistralClient` y lo guarda en el `ServletContext` |
| `web/ChatServlet.java` | **Modo WAR**: `POST /api/chat`; asigna el `conversationId` y devuelve `reply` + `conversationId` |
| `web/HealthServlet.java` | **Modo WAR**: `GET /api/health` (estado, agente y si la API key está configurada) |
| `json/Json.java` | Parser/serializador JSON mínimo hecho solo con el JDK (cero dependencias) |
| `resources/index.html` | Interfaz de chat; guarda el `conversationId`. En local se sirve desde el classpath y en el WAR queda en la raíz del contexto (las URLs son relativas, funcionan en ambos) |
| `agent/` | Proyecto Python del agente (Agents SDK): instrucciones, herramienta RAG `buscar_en_documentos`, tests y Dockerfile para el despliegue gestionado |

## Probar la API directamente (sin navegador)

```bash
# Estado del servicio
curl http://localhost:8080/api/health

# Primer mensaje (crea la conversación y la sesión del agente)
curl -X POST http://localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "¿Cuándo es la Universidad de Verano?"}'
# → {"reply": "...", "conversationId": "..."}

# Pregunta de seguimiento: reuse el conversationId y el agente recuerda el hilo
curl -X POST http://localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"conversationId": "EL_ID_ANTERIOR", "message": "¿Y dónde se celebra?"}'
```

## Desplegar en Payara 6 (WAR)

El proyecto empaqueta como **WAR** (`target/univerano.war`) con servlets Jakarta
(`jakarta.servlet.*`, API `provided`: Payara la pone en tiempo de ejecución). El
`Main` y el `ChatServer` locales quedan fuera del WAR.

```bash
mvn package        # genera target/univerano.war
```

**Las variables de entorno NO viajan en el WAR**: se leen con `System.getenv()` del
proceso del dominio. Defínelas **antes de arrancar Payara** (si cambian, reinicia el
dominio):

```bash
# Opción 1: en la propia orden de arranque
MISTRAL_API_KEY="tu_api_key" MISTRAL_AGENT_NAME="univerano-agent" \
  asadmin start-domain

# Opción 2 (recomendada en servidor): service systemd del dominio con
# Environment="MISTRAL_API_KEY=..." y Environment="MISTRAL_AGENT_NAME=univerano-agent"

# Desplegar (con el dominio ya arrancado)
asadmin deploy --contextroot univerano target/univerano.war
# Redeploy tras un cambio: asadmin deploy --force=true --contextroot univerano target/univerano.war
```

URLs resultante (context root `/univerano`):

- Chat: `http://servidor:8080/univerano/` (en producción, HTTPS por el listener 8181)
- Salud: `http://servidor:8080/univerano/api/health` → debe decir `"apiKeyConfigured": true`
  y `"agent": "univerano-agent"`. Si dice `false`, las variables no le están llegando
  al dominio: revísalas y reinicia Payara.

Seguridad: la API key solo en el entorno del servidor, **nunca dentro del WAR**.
Expón el chat detrás de HTTPS y con autenticación a nivel de Payara.

Verificado en Payara 6.2025.11: despliegue del WAR, lectura de las variables de
entorno, chat con sesión durable y memoria en los seguimientos.

## Solución de problemas

- **`Falta la variable de entorno MISTRAL_API_KEY`** → añádela en la Run Configuration.
- **Error 401 de la API de Mistral** → la API key es incorrecta o está revocada.
- **Error 404 con el agente** → `MISTRAL_AGENT_NAME` no coincide con el nombre desplegado
  (`mistral agents list` lista los agentes de tu workspace) o el agente no está desplegado.
- **El agente responde que no encuentra los documentos** → la library mIADocs no es
  accesible para la identidad de la API key del despliegue: compártela con el workspace
  (Viewer) y revisa el secreto bindéado en el despliegue (ver [agent/README.md](agent/README.md)).
- **El proyecto no compila en IntelliJ** → asegúrate de que el Project SDK es Java 17+.
- **Puerto 8080 ocupado** → define `PORT=8081` en las variables de entorno.

## Seguridad

- La API key nunca está en el código: solo se lee de `MISTRAL_API_KEY`.
- `.env` está en `.gitignore`; no subas claves a Git. Si una se filtra, revócala en la consola de Mistral.
- El servidor escucha solo en `127.0.0.1`. Si algún día lo expones en red, hazlo detrás de HTTPS
  y con autenticación (por ejemplo, un proxy inverso), nunca directamente. La API key de Mistral
  debe quedar solo en el backend: nunca la envíes al navegador.
