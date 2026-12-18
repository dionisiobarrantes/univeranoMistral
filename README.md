# Chatbot web en Java con tus documentos de Mistral (RAG)

Chatbot web hecho en Java 17+ (sin dependencias externas) que responde usando el LLM de
Mistral y **tus documentos cargados en Mistral vía RAG** (las *librerías* de documentos
de tu workspace en [La Plateforme](https://console.mistral.ai)).

Flujo:

```
Navegador ──► POST /api/chat ──► MistralClient ──► POST /v1/conversations con herramienta
                                                          "document_library" sobre tus librerías
                                                          (busca en tus documentos y responde)
```

El proyecto está pensado para abrirse directamente en **IntelliJ IDEA**.

## Requisitos

- **JDK 17 o superior** (Project SDK en IntelliJ: File → Project Structure → Project → SDK 17+)
- **IntelliJ IDEA** (Community o Ultimate)
- Una cuenta en [console.mistral.ai](https://console.mistral.ai) con una **API key**
- Tus documentos ya subidos a una **librería** de Mistral (ver paso 2)

## Paso 1: Crear la API key de Mistral

1. Entra en [console.mistral.ai](https://console.mistral.ai) → tu workspace → **API keys** → **Create API key**.
2. Copia la clave (empieza por algo como `...`). **Nunca la pongas en el código ni la subas a Git.**
   Este proyecto solo la lee de la variable de entorno `MISTRAL_API_KEY`.

## Paso 2: Tener tus documentos en una librería RAG de Mistral

Tus "librerías" son las colecciones de documentos que subiste a Mistral. Hay dos formas:

**Opción A (recomendada, consola web):**
1. En [console.mistral.ai](https://console.mistral.ai) → **Build → Libraries** → **Create library**.
2. Dale un nombre y **sube tus archivos** (PDF, TXT, MD, DOCX, CSV...).
3. Copia el **library_id** (aparece en la lista de librerías o en la URL al abrirla).

**Opción B (por API, con curl):**

```bash
export MISTRAL_API_KEY=tu_api_key

# Crear la librería
curl https://api.mistral.ai/v1/libraries \
  -H "Authorization: Bearer $MISTRAL_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"name": "mis-documentos"}'
# → copia el "id" de la respuesta

# Subir un archivo y adjuntarlo a la librería
curl https://api.mistral.ai/v1/files \
  -H "Authorization: Bearer $MISTRAL_API_KEY" \
  -F "file=@documento.pdf" -F "purpose=ocr"
# → copia el "id" del archivo

curl https://api.mistral.ai/v1/libraries/TU_LIBRARY_ID/files \
  -H "Authorization: Bearer $MISTRAL_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"file_id": "TU_FILE_ID"}'

# Listar tus librerías para encontrar el id
curl https://api.mistral.ai/v1/libraries \
  -H "Authorization: Bearer $MISTRAL_API_KEY"
```

## Paso 3: Abrir el proyecto en IntelliJ IDEA

1. En IntelliJ: **File → Open...** y selecciona la carpeta `chatbot-mistral`.
   IntelliJ detectará el `pom.xml` y lo importará como proyecto Maven
   (no hay ninguna dependencia externa que descargar: solo usa el JDK).
2. Verifica el SDK: **File → Project Structure → Project** → SDK = 17 (o superior), Language level = 17.
3. Si IntelliJ no detecta Maven: **File → New → Project from Existing Sources...** → selecciona la carpeta
   → elige la opción sin build system y marca `src/main/java` como *Sources* y `src/main/resources` como *Resources*.

## Paso 4: Configurar la Run Configuration con tus variables

1. Abre `src/main/java/com/example/chatbot/Main.java`.
2. Clic en la gutter junto a `main` → **Run 'Main'** (la primera vez), o **Run → Edit Configurations...**
3. En la configuración de `Main`, en **Environment variables** añade:

   ```
   MISTRAL_API_KEY=tu_api_key_de_mistral
   MISTRAL_LIBRARY_IDS=tu_library_id            (varios ids separados por coma, si quieres)
   ```

   Opcionales:

   ```
   MISTRAL_MODEL=mistral-large-latest           (modelo por defecto)
   MISTRAL_AGENT_ID=ag_xxxxxxxx                 (opcional: usa un agent/Managed Agent existente
                                                 en lugar de document_library directo)
   MISTRAL_AGENT_INSTRUCTIONS="..."             (instrucciones del modo RAG con librerías)
   PORT=8080                                    (puerto del servidor local)

   (`MISTRAL_AGENT_NAME` ya no se usa: la app no crea agents.)
   ```

   En IntelliJ las variables de entorno se ponen en el campo **Environment variables** de la
   Run Configuration, separadas por `;` (en Linux/Mac también valen saltos de línea).

## Paso 5: Ejecutar

1. **Run 'Main'** (▶). En la consola verás:

   ```
   Chatbot con Mistral (RAG) arrancado
   Abre en tu navegador: http://localhost:8080
   Modo: RAG con librerías [tu_library_id]
   ```

2. Abre [http://localhost:8080](http://localhost:8080) y chatea. El servidor solo escucha en
   `127.0.0.1` (tu máquina local).

## Cómo funciona por dentro

| Archivo | Qué hace |
|---|---|
| `Main.java` | Arranca el servidor web en el puerto configurado |
| `config/AppConfig.java` | Lee la configuración de variables de entorno |
| `mistral/MistralClient.java` | Cliente de la API de Mistral: si hay `MISTRAL_LIBRARY_IDS`, conversa por `/v1/conversations` pasando la herramienta `document_library` con tus librerías (sin crear agents); si se define `MISTRAL_AGENT_ID`, usa ese agent existente; si no hay RAG, usa `/v1/chat/completions` directo |
| `web/ChatServer.java` | Servidor HTTP (solo localhost) con `GET /`, `GET /api/health`, `GET /api/config` y `POST /api/chat` |
| `json/Json.java` | Parser/serializador JSON mínimo hecho solo con el JDK (cero dependencias) |
| `resources/static/index.html` | Interfaz de chat del navegador |
| `resources/app.json` | Propiedades de la interfaz: `title` y `subtitle` (título principal y secundario del chat), servidos en `GET /api/config` |

En modo RAG el cliente **no crea ningún agent** (las organizaciones que solo admiten
*Managed Agents* rechazan `POST /v1/agents` con un 403). En su lugar, cada mensaje se envía
a la **Conversations API** (`POST /v1/conversations`) con el modelo, las instrucciones y la
herramienta `document_library` apuntando a tus librerías (`store: false`, porque el historial
ya lo gestiona el navegador). Si prefieres usar un agent que ya exista (por ejemplo un
*Managed Agent* creado en la consola de La Plateforme), define `MISTRAL_AGENT_ID` en lugar de
`MISTRAL_LIBRARY_IDS`.

## Probar la API directamente (sin navegador)

```bash
# Estado del servicio
curl http://localhost:8080/api/health

# Enviar un mensaje (con historial opcional)
curl -X POST http://localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "¿De qué trata mi documento?", "history": []}'
# → {"reply": "..."}
```

## Solución de problemas

- **`Falta la variable de entorno MISTRAL_API_KEY`** → la añadiste mal en la Run Configuration; revisa el campo *Environment variables*.
- **Error 401 de la API de Mistral** → la API key es incorrecta o está revocada; créala de nuevo en la consola.
- **Error 403 `Creating agents is not available for this organization. Use Managed Agents instead`** → tu organización no permite crear agents por API (`POST /v1/agents`). La app ya no crea agents: en modo RAG usa `/v1/conversations` con `document_library`. Si sigues viéndolo, estás ejecutando una versión antigua; para usar un agent existente define `MISTRAL_AGENT_ID`.
- **Error 500 `Failed to generate response` (code 3000)** → error genérico del lado de Mistral al generar la respuesta (a menudo transitorio: la app reintenta una vez automáticamente solo en 5xx). Si persiste: comprueba que la librería existe y es accesible con tu API key (`GET /v1/libraries`), que sus documentos están procesados (`GET /v1/libraries/<library_id>/documents`, estado `Completed`) y que, si la creaste en Le Chat/Vibe, está compartida con la organización (`POST /v1/libraries/<library_id>/share` con `share_with_type: "Org"`). Para aislar el problema, prueba también sin `MISTRAL_LIBRARY_IDS` (modo chat directo).
- **Error 404 con el agent/librería** → el `library_id` no existe en tu workspace; listarlo con `GET /v1/libraries` (comando del paso 2).
- **El proyecto no compila en IntelliJ** → asegúrate de que el Project SDK es Java 17+ (`File → Project Structure`).
- **Puerto 8080 ocupado** → define `PORT=8081` en las variables de entorno.

## Seguridad

- La API key nunca está en el código: solo se lee de `MISTRAL_API_KEY`.
- `.env` está en `.gitignore`; no subas claves a Git. Si una se filtra, revócala en la consola de Mistral.
- El servidor escucha solo en `127.0.0.1`. Si algún día lo expones en red, hazlo detrás de HTTPS
  y con autenticación (por ejemplo, un proxy inverso), nunca directamente.
