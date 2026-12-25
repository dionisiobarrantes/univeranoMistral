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

- **JDK 17 o superior** (Project SDK en IntelliJ: File → Project Structure → Project → SDK 17+)
- **IntelliJ IDEA** (Community o Ultimate)
- Una cuenta en [console.mistral.ai](https://console.mistral.ai) con una **API key**
- El **agente desplegado** en Mistral Cloud (ver [agent/README.md](agent/README.md))
- Tus documentos en la **library mIADocs**, compartida con el workspace (nivel Viewer)
  para que la pueda leer la identidad del despliegue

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
| `Main.java` | Arranca el servidor web en el puerto configurado |
| `config/AppConfig.java` | Lee la configuración de variables de entorno |
| `mistral/MistralClient.java` | Cliente de la API REST de sesiones: abre una sesión del agente por conversación, inicia un turno por mensaje y lee la respuesta de los eventos (`turn_terminated`) |
| `web/ChatServer.java` | Servidor HTTP (solo localhost) con `GET /`, `GET /api/health` y `POST /api/chat`; asigna el `conversationId` |
| `json/Json.java` | Parser/serializador JSON mínimo hecho solo con el JDK (cero dependencias) |
| `resources/static/index.html` | Interfaz de chat del navegador; guarda el `conversationId` entre mensajes |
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
