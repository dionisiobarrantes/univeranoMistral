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
| `MISTRAL_API_KEY` | (obligatoria) | API key de Mistral que puede leer la library. En el despliegue gestionado puede llegar sola inyectada; si no, se bindéa un secreto de workspace (ver abajo). `MISTRAL_CLIENT_API_KEY` también vale y tiene prioridad. |
| `MISTRAL_LIBRARY_IDS` | `01a1c7e2-2584-7583-a4eb-916575296d68` (mIADocs) | IDs de las libraries, separados por coma. |
| `MISTRAL_MODEL` | `mistral-large-latest` | Modelo del agente y de la consulta RAG. |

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
  --secret-binding MISTRAL_API_KEY=secret:workspace:univerano-mistral-api-key
```

Crea antes en [Studio → Secrets](https://console.mistral.ai/secrets) el secreto
`univerano-mistral-api-key` con una API key que lea mIADocs. Si el worker ya recibe
una key inyectada por la plataforma, puedes desplegar sin `--secret-binding`.

## Interactuar con el agente desplegado

- **Desde Vibe**: `mistral agents chat univerano-agent`, o el enlace de Vibe Code Web
  que imprime el deploy (`https://chat.mistral.ai/managed-agents/univerano-agent...`).
- **Desde la app Java** del repo raíz: la API REST de sesiones
  (`POST /v2/agents/sessions`, `POST /v2/agents/sessions/{id}/turn/start`,
  `GET /v2/agents/sessions/{id}/events/history`), con un `session_id` por conversación.
- Logs: `uv run agents logs univerano-agent --follow`.
