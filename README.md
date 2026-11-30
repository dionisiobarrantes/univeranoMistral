# Chatbot web en Java con tus documentos de Mistral (RAG)

Chatbot web hecho en Java 17+ (sin dependencias externas) que responde usando el LLM de
Mistral y **tus documentos cargados en Mistral vía RAG** (las *librerías* de documentos
de tu cuenta en Mistral / Le Chat).

Flujo:

```
Navegador ──► POST /api/chat ──► MistralClient ──► POST /v1/conversations
                                                          con model + tools=[{type:"document_library",
                                                                               library_ids:[tus librerías]}], store=false
                                                          (el servidor busca en tus documentos y responde)
```

Si prefieres un agent personalizado, créalo en la consola de Mistral (Le Chat / Studio →
Agents, con la herramienta *Document library*) y define `MISTRAL_AGENT_ID`; la app lo usará
vía `POST /v1/agents/completions`.

El proyecto está pensado para abrirse directamente en **IntelliJ IDEA**.

## Requisitos

- **JDK 17 o superior** (Project SDK en IntelliJ: File → Project Structure → Project → SDK 17+)
- **IntelliJ IDEA** (Community o Ultimate)
- Una cuenta en [console.mistral.ai](https://console.mistral.ai) / [chat.mistral.ai](https://chat.mistral.ai) con una **API key**
- Tus documentos ya subidos a una **librería** de Mistral (ver paso 2)

## Paso 1: Crear la API key de Mistral

1. Entra en [console.mistral.ai](https://console.mistral.ai) → tu workspace → **API keys** → **Create API key**.
2. Ponle el nombre que quieras (p. ej. `univeranoAPI`) y **copia el valor de la clave** (se muestra una sola vez).
   Ese valor es el que va en `MISTRAL_API_KEY`; el nombre es solo una etiqueta.
   **Nunca la pongas en el código ni la subas a Git.** Este proyecto solo la lee de la
   variable de entorno `MISTRAL_API_KEY`.

## Paso 2: Tener tus documentos en una librería RAG de Mistral

**Opción A (recomendada, consola web):**
1. En [chat.mistral.ai](https://chat.mistral.ai) → **Libraries** → crea una librería y **sube tus archivos**
   (PDF, TXT, MD, DOCX, CSV...). El **library_id aparece en la URL**: `https://chat.mistral.ai/libraries/<library_id>`.
2. Si tu organización lo exige, un admin debe **compartir la librería con la organización**
   (para que la API key pueda usarla).

**Opción B (API de La Plateforme, con curl):**

```bash
curl https://api.mistral.ai/v1/libraries \
  -H "Authorization: Bearer $MISTRAL_API_KEY"
# → cada elemento de "data" trae "id" (el library_id) y "name"

# Subir un archivo a una librería existente
curl https://api.mistral.ai/v1/files \
  -H "Authorization: Bearer $MISTRAL_API_KEY" \
  -F "file=@documento.pdf" -F "purpose=retrieval"
# → copia el "id" del archivo

curl https://api.mistral.ai/v1/libraries/TU_LIBRARY_ID/documents \
  -H "Authorization: Bearer $MISTRAL_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"file_id": "TU_FILE_ID"}'
```

## Paso 3: Abrir el proyecto en IntelliJ IDEA

1. Clona el repo (con `gh repo clone dionisiobarrantes/univeranoMistral`, con
   `git clone https://github.com/dionisiobarrantes/univeranoMistral.git`, o desde IntelliJ:
   **File → New → Project from Version Control...** con la URL del repo).
2. **File → Open...** → selecciona la carpeta `univeranoMistral`. IntelliJ detecta el `pom.xml`
   (no hay dependencias externas que descargar: solo usa el JDK).
3. Verifica el SDK: **File → Project Structure → Project** → SDK = 17 (o superior).

## Paso 4: Configurar la Run Configuration con tus variables

1. Abre `src/main/java/com/example/chatbot/Main.java`.
2. Clic derecho sobre la clase → **Run 'Main'** (la primera vez), o **Run → Edit Configurations...**
   → `+` → **Application** → Main class `com.example.chatbot.Main`.
3. En el campo **Environment variables** (en Windows separa con `;`):

   ```
   MISTRAL_API_KEY=valor_de_la_api_key;MISTRAL_LIBRARY_IDS=tu_library_id
   ```

   Varias librerías separadas por coma: `MISTRAL_LIBRARY_IDS=clxxx,clYYY`.

   Variables opcionales:

   ```
   MISTRAL_MODEL=mistral-large-latest     (modelo por defecto)
   MISTRAL_AGENT_ID=ag_xxxxxxxx           (usa un agent creado en la consola, vía /v1/agents/completions)
   MISTRAL_SYSTEM_PROMPT=...              (system prompt; por defecto: respuesta en español, concisa y en Markdown)
   PORT=8080                              (puerto del servidor local)
   ```

## Paso 5: Ejecutar

1. **Run ▶** en la configuración. En la consola verás:

   ```
   Chatbot con Mistral (RAG) arrancado
   Abre en tu navegador: http://localhost:8080
   Modo: RAG document_library con librerías [tu_library_id]
   ```

2. Abre [http://localhost:8080](http://localhost:8080) y chatea. El servidor solo escucha en
   `127.0.0.1` (tu máquina local).

## Cómo funciona por dentro

| Archivo | Qué hace |
|---|---|
| `Main.java` | Arranca el servidor web en el puerto configurado |
| `config/AppConfig.java` | Lee la configuración de variables de entorno |
| `mistral/MistralClient.java` | Cliente de la API de Mistral. Con `MISTRAL_LIBRARY_IDS` usa la Conversations API (`/v1/conversations` con `tools=[{"type":"document_library","library_ids":[...]}]`, `store=false`) para RAG sin crear agent. Con `MISTRAL_AGENT_ID` usa `/v1/agents/completions`. Si no hay nada, chat directo. Añade un system prompt configurable para respuestas concisas en Markdown |
| `web/ChatServer.java` | Servidor HTTP (solo localhost) con `GET /`, `GET /api/health` y `POST /api/chat` |
| `json/Json.java` | Parser/serializador JSON mínimo hecho solo con el JDK (cero dependencias) |
| `resources/static/index.html` | Interfaz de chat del navegador |

## Probar la API directamente (sin navegador)

```bash
curl http://localhost:8080/api/health

curl -X POST http://localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "¿De qué trata mi documento?", "history": []}'
# → {"reply": "..."}
```

## Solución de problemas

- **`Error 403 ... "Creating agents is not available for this organization. Use Managed Agents instead."`** →
  Tu organización no permite crear agents por API y la app **ya no lo intenta**. Con `MISTRAL_LIBRARY_IDS` usa
  la Conversations API (`/v1/conversations` con `document_library` directo). Si quieres un agent propio
  (instrucciones a medida), créalo en la consola como *Managed Agent* (Le Chat / Studio → Agents, herramienta
  *Document library* + tus librerías), copia su `agent_id` (`ag_...`) y ponlo en `MISTRAL_AGENT_ID`: la app lo
  usará vía `/v1/agents/completions` sin crear nada.
- **Las herramientas integradas no van en `/v1/chat/completions`** → `document_library`, `web_search`, etc.
  solo funcionan en `/v1/conversations` o con agents; en chat completions la API devolvería los `tool_calls`
  sin ejecutarlos. Por eso este proyecto usa `/v1/conversations` para el modo RAG.
- **`Falló la Conversations API de Mistral: Error 4xx ...`** → el navegador muestra el error real devuelto
  por Mistral. Revisa que el `library_id` existe (`GET /v1/libraries`) y que la librería está compartida con tu
  organización si aplica.
- **Las respuestas salen como texto plano o muy largas** → la interfaz ya renderiza Markdown (títulos, listas,
  negritas, código). Si las respuestas te parecen demasiado largas, ajusta `MISTRAL_SYSTEM_PROMPT` en las
  variables de entorno de la Run Configuration (por defecto pide respuestas concisas en español).
- **`Falta la variable de entorno MISTRAL_API_KEY`** → la añadiste mal en la Run Configuration; revisa el campo *Environment variables*.
- **Error 401 de la API de Mistral** → la API key es incorrecta o está revocada; créala de nuevo en la consola.
- **Error 404/403 con la librería** → el `library_id` no existe o la librería no está compartida con tu organización;
  revisa `GET /v1/libraries` y los permisos en la consola.
- **El proyecto no compila en IntelliJ** → asegúrate de que el Project SDK es Java 17+ (`File → Project Structure`).
- **Puerto 8080 ocupado** → define `PORT=8081` en las variables de entorno.

## Seguridad

- La API key nunca está en el código: solo se lee de `MISTRAL_API_KEY`.
- `.env` está en `.gitignore`; no subas claves a Git. Si una se filtra, revócala en la consola de Mistral.
- El servidor escucha solo en `127.0.0.1`. Si algún día lo expones en red, hazlo detrás de HTTPS
  y con autenticación (por ejemplo, un proxy inverso), nunca directamente.
