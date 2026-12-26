import asyncio
import os
from unittest.mock import AsyncMock, MagicMock, patch

import pytest

import main

LIBRARY_ID = "01a1c7e2-2584-7583-a4eb-916575296d68"


def test_library_ids_default():
    with patch.dict(os.environ, {}, clear=True):
        assert main.library_ids() == [LIBRARY_ID]


def test_library_ids_from_env():
    with patch.dict(os.environ, {"MISTRAL_LIBRARY_IDS": "abc, def ,,"}, clear=True):
        assert main.library_ids() == ["abc", "def"]


def test_api_key_missing():
    with patch.dict(os.environ, {}, clear=True):
        with pytest.raises(main.agents.ToolError):
            main.api_key()


def test_api_key_accepts_client_key():
    with patch.dict(os.environ, {"MISTRAL_CLIENT_API_KEY": "k"}, clear=True):
        assert main.api_key() == "k"


def test_api_key_prefers_univerano_key():
    with patch.dict(
        os.environ,
        {"UNIVERA_MISTRAL_API_KEY": "u", "MISTRAL_API_KEY": "m"},
        clear=True,
    ):
        assert main.api_key() == "u"


def test_text_of_string():
    assert main.text_of("hola") == "hola"


def test_text_of_chunks():
    chunks = [
        main.api_models.TextChunk(text="hola "),
        main.api_models.TextChunk(text="mundo"),
    ]
    assert main.text_of(chunks) == "hola mundo"


def _client_with_outputs(outputs):
    client = MagicMock()
    response = MagicMock()
    response.outputs = outputs
    client.beta.conversations.start_async = AsyncMock(return_value=response)
    return client


def test_buscar_en_documentos_usa_document_library():
    entry = main.api_models.MessageOutputEntry.model_construct(
        content="Respuesta con fuente."
    )
    client = _client_with_outputs([entry])
    with (
        patch.dict(os.environ, {"MISTRAL_API_KEY": "test-key"}, clear=True),
        patch.object(main, "Mistral", return_value=client),
    ):
        result = asyncio.run(main.buscar_en_documentos("¿Cuándo es el evento?"))

    assert result == "Respuesta con fuente."
    kwargs = client.beta.conversations.start_async.call_args.kwargs
    assert kwargs["inputs"] == "¿Cuándo es el evento?"
    assert kwargs["store"] is False
    assert kwargs["tools"] == [
        {"type": "document_library", "library_ids": [LIBRARY_ID]}
    ]


def test_buscar_en_documentos_sin_respuesta():
    client = _client_with_outputs([])
    with (
        patch.dict(os.environ, {"MISTRAL_API_KEY": "test-key"}, clear=True),
        patch.object(main, "Mistral", return_value=client),
    ):
        result = asyncio.run(main.buscar_en_documentos("pregunta"))
    assert "No he encontrado" in result


def test_buscar_en_documentos_mapea_no_consta():
    entry = main.api_models.MessageOutputEntry.model_construct(content="NO_CONSTA")
    client = _client_with_outputs([entry])
    with (
        patch.dict(os.environ, {"MISTRAL_API_KEY": "test-key"}, clear=True),
        patch.object(main, "Mistral", return_value=client),
    ):
        result = asyncio.run(main.buscar_en_documentos("pregunta"))
    assert "No he encontrado" in result


def test_buscar_en_documentos_error_de_api():
    client = MagicMock()
    client.beta.conversations.start_async = AsyncMock(
        side_effect=RuntimeError("401 Unauthorized")
    )
    with (
        patch.dict(os.environ, {"MISTRAL_API_KEY": "test-key"}, clear=True),
        patch.object(main, "Mistral", return_value=client),
    ):
        with pytest.raises(main.agents.ToolError, match="401"):
            asyncio.run(main.buscar_en_documentos("pregunta"))


def test_agent_definition():
    assert main.agent.name == "univerano-agent"
    assert main.agent.model == main.MODEL
    assert "buscar_en_documentos" in main.agent.instructions
