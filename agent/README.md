# univerano-agent

Agente conversacional (Mistral Agents SDK, Python) que responde preguntas sobre la
XVI Universidad de Verano Anticapitalista buscando en la library de documentos
**mIADocs** con RAG (herramienta alojada `document_library`).

- **Una sola herramienta**, `buscar_en_documentos`, de solo lectura: consulta la
  library vía API de Conversations. No hay sandbox, ni shell, ni ejecución de código.
- **Memoria por sesión**: cada conversación es una sesión durable en Mistral; las
  preguntas de seguimiento recuerdan el hilo (límites: 4 h de inactividad, 24 h totales).
- Responde siempre en español y solo con lo que dicen los documentos; si no encuentra
  el dato, lo dice y recuerda los canales oficiales.

## Configuración (variables de entorno)

| Variable | Por defecto | Qué es |
|---|---|---|
| `UNIVERA_MISTRAL_API_KEY` | (obligatoria en el despliegue) | API key de Mistral que puede leer la library. En local vale también `MISTRAL_API_KEY` (o `MISTRAL_CLIENT_API_KEY`). En el despliegue gestionado `MISTRAL_API_KEY` es un nombre reservado por la plataforma: se bindéa el secreto del workspace a `UNIVERA_MISTRAL_API_KEY` (ver abajo). |
| `MISTRAL_LIBRARY_IDS` | `01a1c7e2-2584-7583-a4eb-916575296d68` (mIADocs) | IDs de las libraries, separados por coma. |
| `MISTRAL_MODEL` | `mistral-large-latest` | Modelo del agente, el que redacta la respuesta final al usuario. |
| `MISTRAL_RAG_MODEL` | `mistral-small-latest` | Modelo de la consulta interna a los documentos (extrae los datos; más rápido y barata). |

La library debe ser accesible para la identidad de la API key: si es privada de un
usuario, compártela con el workspace (nivel Viewer) en Studio.

## Probar en local

```bash
cd agent
# .env con MISTRAL_API_KEY=... (nunca se sube a git)
uv run --env-file .env agents chat -m "¿Cuánto cuesta la acampada completa?"
uv run --env-file .env agents chat   # conversación con memoria
```

## Tests (sin red ni API key)

```bash
uv run pytest test_main.py -q
```

## Desplegar en Mistral Cloud (gestionado)

Requisitos: repo pusheado a GitHub con la Mistral GitHub App instalada, GitHub
conectado en Studio, y un usuario con rol de Workflows (Developer o Workspace
Contributor). Plan pay-as-you-go o Enterprise.

```bash
git add agent && git commit -m "Add univerano-agent" && git push
cd agent
uv run --env-file .env agents deploy --yes \
  --secret-binding UNIVERA_MISTRAL_API_KEY=secret:workspace:univerano-mistral-api-key
```

Crea antes en [Studio → Secrets](https://console.mistral.ai/secrets) el secreto
`univerano-mistral-api-key` con una API key que lea mIADocs. `MISTRAL_API_KEY` es un
nombre de variable reservado por la plataforma, por eso el binding usa
`UNIVERA_MISTRAL_API_KEY` (el nombre del secreto y el de la variable son independientes).

## Interactuar con el agente desplegado

- **Desde Vibe**: `mistral agents chat univerano-agent`, o el enlace de Vibe Code Web
  que imprime el deploy (`https://chat.mistral.ai/managed-agents/univerano-agent...`).
- **Desde la app Java** del repo raíz: la API REST de sesiones
  (`POST /v2/agents/sessions`, `POST /v2/agents/sessions/{id}/turn/start`,
  `GET /v2/agents/sessions/{id}/events/history`), con un `session_id` por conversación.
- Logs: `uv run agents logs univerano-agent --follow`.
