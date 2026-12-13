# Chatbot web en Java con tus documentos de Mistral (RAG)

Chatbot web hecho en Java 17+ (sin dependencias externas) que responde usando el LLM de
Mistral y **tus documentos cargados en Mistral vía RAG** (las *librerías* de documentos
de tu workspace en [La Plateforme](https://console.mistral.ai)).

Flujo:

```
Navegador ──► POST /api/chat ──► MistralClient ──► agent de Mistral con herramienta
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
   MISTRAL_AGENT_NAME=Chatbot RAG               (nombre del agent que se crea)
   MISTRAL_SYSTEM_PROMPT=...                    (estilo de respuesta en modo directo;
                                                 por defecto: sencillo y coloquial)
   PORT=8080                                    (puerto del servidor local)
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

## Generar un WAR (despliegue en Payara 6 o Tomcat 10.1+)

El proyecto empaqueta como **WAR**:

```bash
mvn package
# genera target/chatbotMistral.war
```

El context root por defecto sale del nombre del WAR: `chatbotMistral.war` → `/chatbotMistral`
(en Payara puedes cambiarlo al desplegar con `--contextroot /otro`).

El WAR usa el namespace `jakarta.*` (Servlet 6.0), así que sirve para contenedores
**Jakarta EE 10**: **Payara Server 6.x** o **Apache Tomcat 10.1+**. Payara 5 y Tomcat 9
usan `javax.*` y no son compatibles.

### Despliegue en Payara Server 6

1. Arranca el dominio: `bin/asadmin start-domain` (HTTP en el puerto 8080 por defecto).
2. Configura las variables como opciones JVM del dominio (la app también admite las
   variables de entorno del proceso, pero en Payara lo habitual es `-D`):

   ```bash
   asadmin create-jvm-options "-DMISTRAL_API_KEY=tu_api_key"
   asadmin create-jvm-options "-DMISTRAL_LIBRARY_IDS=tu_library_id"
   asadmin create-jvm-options "-DMISTRAL_MODEL=mistral-large-latest"   # opcional
   asadmin restart-domain
   ```

   La API key queda guardada en `domain.xml`: no subas ese archivo a Git.
3. Despliega el WAR con el context root que prefieras:

   ```bash
   asadmin deploy target/chatbotMistral.war
   # equivalente: copiar el WAR a glassfish/domains/domain1/autodeploy/
   ```

4. Abre `http://localhost:8080/chatbotMistral/` (API en `GET /chatbotMistral/api/health` y
   `POST /chatbotMistral/api/chat`).

   Para actualizar la app: `asadmin redeploy --name chatbotMistral target/chatbotMistral.war`.
   Para quitarla: `asadmin undeploy chatbotMistral`.

### Despliegue en Tomcat 10.1+

1. Copia el WAR a la carpeta `webapps/` de Tomcat (renómbralo a `ROOT.war` si quieres
   servirlo en la raíz del servidor).
2. Define en el entorno de Tomcat las mismas variables (`MISTRAL_API_KEY`,
   `MISTRAL_LIBRARY_IDS`, ...).
3. Arranca Tomcat y abre `http://localhost:8080/chatbotMistral/`.

La única dependencia añadida es `jakarta.servlet-api` con *scope* `provided`: no se
incluye dentro del WAR (la aporta el contenedor). En modo standalone con `Main` el
proyecto sigue sin dependencias externas. Dentro del WAR la variable `PORT` ya no
aplica: el puerto lo gestiona el servidor de aplicaciones.

## Cómo funciona por dentro

| Archivo | Qué hace |
|---|---|
| `Main.java` | Arranca el servidor web en el puerto configurado |
| `config/AppConfig.java` | Lee la configuración de variables de entorno (o propiedades `-D` del sistema, útil en Payara) |
| `mistral/MistralClient.java` | Cliente de la API de Mistral: si hay `MISTRAL_LIBRARY_IDS`, crea (una vez) un **agent** con la herramienta `document_library` apuntando a tus librerías y conversa por `/v1/agents/completions`; si no, usa `/v1/chat/completions` directo |
| `web/ChatServer.java` | Servidor HTTP (solo localhost) con `GET /`, `GET /api/health` y `POST /api/chat` |
| `web/ChatServlet.java` | Punto de entrada del WAR (misma interfaz y API que `ChatServer`) para desplegar en Tomcat 10.1+ |
| `json/Json.java` | Parser/serializador JSON mínimo hecho solo con el JDK (cero dependencias) |
| `resources/static/index.html` | Interfaz de chat del navegador |

La primera vez que chatees en modo RAG, el cliente crea automáticamente un **agent** de Mistral
con tus librerías como herramienta `document_library`; el id del agent se reutiliza en memoria
para el resto de mensajes. Si prefieres reutilizar un agent que ya tengas creado, define
`MISTRAL_AGENT_ID` en lugar de `MISTRAL_LIBRARY_IDS`.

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
- **Error 404 con el agent/librería** → el `library_id` no existe en tu workspace; listarlo con `GET /v1/libraries` (comando del paso 2).
- **El proyecto no compila en IntelliJ** → asegúrate de que el Project SDK es Java 17+ (`File → Project Structure`).
- **Puerto 8080 ocupado** → define `PORT=8081` en las variables de entorno.

## Seguridad

- La API key nunca está en el código: solo se lee de `MISTRAL_API_KEY`.
- `.env` está en `.gitignore`; no subas claves a Git. Si una se filtra, revócala en la consola de Mistral.
- El servidor escucha solo en `127.0.0.1`. Si algún día lo expones en red, hazlo detrás de HTTPS
  y con autenticación (por ejemplo, un proxy inverso), nunca directamente.
