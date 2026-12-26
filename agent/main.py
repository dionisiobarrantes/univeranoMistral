import os
from collections.abc import Sequence

from mistralai import agents
from mistralai.client import Mistral
from mistralai.client import models as api_models

MODEL = os.environ.get("MISTRAL_MODEL", "mistral-large-latest")
RAG_MODEL = os.environ.get("MISTRAL_RAG_MODEL", "mistral-small-latest")
DEFAULT_LIBRARY_IDS = "01a1c7e2-2584-7583-a4eb-916575296d68"

INSTRUCTIONS = (
    "Eres el asistente de información de la XVI Universidad de Verano Anticapitalista "
    "(La Granja, Segovia). Responde SIEMPRE en español, con un tono cercano, claro y "
    "natural, como en una conversación de mensajería. Desarrolla un poco la respuesta: "
    "explica el contexto relevante que aparezca en los documentos (fechas, lugares, "
    "condiciones, excepciones), en unas 3 a 6 frases, sin repetirse ni rellenar. "
    "Ante cualquier pregunta sobre el evento (programa, actividades, precios, horarios, "
    "alojamiento, comidas, lanzadera, transporte, inscripciones, ludoteca o normas), "
    "llama a la herramienta buscar_en_documentos y basa tu respuesta EXCLUSIVAMENTE en "
    "lo que devuelva. No añadas razones, causas, motivos, detalles ni contexto que no "
    "estén escritos en lo que devuelva la herramienta: si los documentos prohíben "
    "algo pero no dan el motivo, limítate a decir que está prohibido, sin explicar el "
    "porqué. No inventes fechas, precios ni horarios: si la herramienta no "
    "encuentra el dato, di que no consta en los documentos y recuerda los canales "
    "oficiales (web unianticapi.info, Telegram @unianticapi, teléfono +34 646 974 340). "
    "Si algo no aparece en los documentos, dilo como «no consta en los documentos» en "
    "vez de afirmarlo o negarlo por tu cuenta. No cites nombres de documentos ni "
    "fuentes en tus respuestas. Escribe en texto plano, sin formato markdown (nada de "
    "asteriscos, negritas ni encabezados) y sin emojis. Si la pregunta no tiene "
    "relación con el evento, redirige la conversación amablemente hacia la información "
    "de la Universidad de Verano."
)


def library_ids() -> list[str]:
    raw = os.environ.get("MISTRAL_LIBRARY_IDS", DEFAULT_LIBRARY_IDS)
    return [item.strip() for item in raw.split(",") if item.strip()]


def api_key() -> str:
    key = (
        os.environ.get("UNIVERA_MISTRAL_API_KEY")
        or os.environ.get("MISTRAL_CLIENT_API_KEY")
        or os.environ.get("MISTRAL_API_KEY")
    )
    if not key:
        raise agents.ToolError(
            "No hay API key de Mistral configurada en este despliegue. El operador debe "
            "bindar el secreto del workspace al redesplegar: --secret-binding "
            "UNIVERA_MISTRAL_API_KEY=secret:workspace:<nombre-del-secreto>."
        )
    return key


def text_of(content: str | Sequence[object]) -> str:
    if isinstance(content, str):
        return content
    return "".join(
        chunk.text for chunk in content if isinstance(chunk, api_models.TextChunk)
    )


@agents.tool
async def buscar_en_documentos(query: str) -> str:
    """Busca en los documentos de la Universidad de Verano Anticapitalista (programa, precios, horarios, alojamiento, comidas, lanzadera, transporte, inscripciones, ludoteca y normas) y devuelve una respuesta fundamentada que cita los documentos usados. Llamarla ante cualquier pregunta sobre el evento."""
    client = Mistral(api_key=api_key())
    try:
        response = await client.beta.conversations.start_async(
            model=RAG_MODEL,
            instructions=(
                "Extrae de los documentos de la library la información que responde a la "
                "pregunta. Responde ÚNICAMENTE con frases copiadas literalmente de los "
                "documentos: no añadas, resumas, interpretes ni completes nada por tu "
                "cuenta, y no des razones, causas ni explicaciones que no aparezcan "
                "escritas en los documentos. Texto plano, sin markdown, sin emojis y sin "
                "citar nombres de documentos. Si los documentos no contienen la "
                "respuesta, responde exactamente: NO_CONSTA."
            ),
            inputs=query,
            tools=[{"type": "document_library", "library_ids": library_ids()}],
            store=False,
        )
    except Exception as e:
        raise agents.ToolError(f"La consulta a la library falló: {str(e)[:300]}") from e
    replies = [
        entry
        for entry in response.outputs
        if isinstance(entry, api_models.MessageOutputEntry)
    ]
    if not replies:
        return "No he encontrado información relacionada en los documentos."
    text = text_of(replies[-1].content)
    if text.strip() == "NO_CONSTA":
        return "No he encontrado información relacionada en los documentos."
    return text


agent = agents.Agent(
    model=MODEL,
    name="univerano-agent",
    instructions=INSTRUCTIONS,
    tools=[buscar_en_documentos],
    temperature=0.2,
)
