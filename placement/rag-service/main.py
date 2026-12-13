import hmac
import os
from functools import lru_cache
from pathlib import Path
from typing import Annotated, Any

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, File, Form, HTTPException, Path as ApiPath, UploadFile
from fastapi.responses import Response
from fastapi.security import APIKeyHeader
from pydantic import BaseModel, Field

from conversation_store import (
    MAX_MESSAGE_LENGTH,
    ConversationNotFound,
    ConversationStorageError,
    ConversationStore,
    validate_conversation_id,
)
from openrouter_client import OpenRouterClient, OpenRouterError
from pdf_processor import extract_pdf_text
from rag_service import DocumentDeletionError, EmbeddingAPIError, RagService

load_dotenv()

app = FastAPI(title="Campus Placement RAG Service")
MAX_PDF_SIZE_BYTES = 10 * 1024 * 1024
MAX_RECENT_MESSAGES = int(os.getenv("CONVERSATION_HISTORY_LIMIT", "10"))
DEFAULT_DATABASE_PATH = Path(__file__).resolve().parent / "conversations.sqlite3"
NO_DOCUMENTS_ANSWER = "I couldn't find that information in the available company documents."
internal_api_key_header = APIKeyHeader(
    name="X-Internal-API-Key",
    auto_error=False,
)


class AskRequest(BaseModel):
    question: str = Field(min_length=1, max_length=MAX_MESSAGE_LENGTH)
    company_id: str = Field(min_length=1, max_length=128)
    conversation_id: str | None = Field(default=None, max_length=32)


@lru_cache(maxsize=1)
def get_conversation_store() -> ConversationStore:
    database_path = os.getenv("CONVERSATION_DB_PATH", str(DEFAULT_DATABASE_PATH))
    return ConversationStore(database_path, history_limit=MAX_RECENT_MESSAGES)


@lru_cache(maxsize=1)
def get_rag_service() -> RagService:
    return RagService()


def get_openrouter_client() -> OpenRouterClient:
    return OpenRouterClient()


def require_internal_api_key(
    internal_api_key: Annotated[
        str | None, Depends(internal_api_key_header)
    ] = None,
) -> None:
    expected_api_key = os.getenv("RAG_INTERNAL_API_KEY", "")
    if (
        not expected_api_key
        or not internal_api_key
        or not hmac.compare_digest(
            internal_api_key.encode("utf-8"),
            expected_api_key.encode("utf-8"),
        )
    ):
        raise HTTPException(status_code=401, detail="Unauthorized")


@app.get("/health")
def health_check() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/documents/extract")
async def extract_document(
    file: UploadFile = File(...),
    _: None = Depends(require_internal_api_key),
) -> dict[str, int | str]:
    pdf_bytes = await file.read(MAX_PDF_SIZE_BYTES + 1)
    if not pdf_bytes:
        raise HTTPException(status_code=400, detail="The uploaded PDF is empty.")
    if len(pdf_bytes) > MAX_PDF_SIZE_BYTES:
        raise HTTPException(status_code=413, detail="The uploaded PDF exceeds the 10 MB limit.")

    try:
        extracted_text, page_count = extract_pdf_text(pdf_bytes)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc

    return {"page_count": page_count, "extracted_text": extracted_text}


@app.post("/documents/index", status_code=201)
async def index_document(
    company_id: Annotated[str, Form(min_length=1, max_length=128)],
    file: UploadFile = File(...),
    source_document_id: Annotated[str | None, Form(max_length=128)] = None,
    rag: RagService = Depends(get_rag_service),
    _: None = Depends(require_internal_api_key),
) -> dict[str, int | str]:
    if not company_id.strip():
        raise HTTPException(status_code=400, detail="company_id must not be empty.")
    if source_document_id is not None and not source_document_id.strip():
        raise HTTPException(status_code=400, detail="source_document_id must not be empty.")
    pdf_bytes = await file.read(MAX_PDF_SIZE_BYTES + 1)
    if not pdf_bytes:
        raise HTTPException(status_code=400, detail="The uploaded PDF is empty.")
    if len(pdf_bytes) > MAX_PDF_SIZE_BYTES:
        raise HTTPException(status_code=413, detail="The uploaded PDF exceeds the 10 MB limit.")
    try:
        extracted_text, _ = extract_pdf_text(pdf_bytes)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    try:
        if source_document_id is None:
            chunk_count = rag.index_document(company_id.strip(), extracted_text)
        else:
            chunk_count = rag.index_document(
                company_id.strip(), extracted_text, source_document_id.strip()
            )
    except EmbeddingAPIError as exc:
        raise HTTPException(status_code=exc.status_code, detail=str(exc)) from exc
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"company_id": company_id.strip(), "chunk_count": chunk_count}


@app.delete("/documents/{source_document_id}/index", status_code=204)
def delete_indexed_document(
    source_document_id: Annotated[str, ApiPath(min_length=1, max_length=128)],
    rag: RagService = Depends(get_rag_service),
    _: None = Depends(require_internal_api_key),
) -> Response:
    if not source_document_id.strip():
        raise HTTPException(status_code=400, detail="source_document_id must not be empty.")
    try:
        rag.delete_document(source_document_id.strip())
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except DocumentDeletionError as exc:
        raise HTTPException(
            status_code=503, detail="Document index deletion is unavailable."
        ) from exc
    return Response(status_code=204)


@app.post("/conversations", status_code=201)
def create_conversation(
    store: ConversationStore = Depends(get_conversation_store),
    _: None = Depends(require_internal_api_key),
) -> dict[str, str]:
    try:
        return store.create_conversation()
    except ConversationStorageError as exc:
        raise HTTPException(status_code=503, detail="Conversation storage is unavailable.") from exc


@app.get("/conversations/{conversation_id}/history")
def get_conversation_history(
    conversation_id: str,
    store: ConversationStore = Depends(get_conversation_store),
    _: None = Depends(require_internal_api_key),
) -> dict[str, Any]:
    try:
        validate_conversation_id(conversation_id)
        return store.get_history(conversation_id)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Invalid conversation_id.") from exc
    except ConversationNotFound as exc:
        raise HTTPException(status_code=404, detail="Conversation not found.") from exc
    except ConversationStorageError as exc:
        raise HTTPException(status_code=503, detail="Conversation storage is unavailable.") from exc


@app.delete("/conversations/{conversation_id}", status_code=204)
def delete_conversation(
    conversation_id: str,
    store: ConversationStore = Depends(get_conversation_store),
    _: None = Depends(require_internal_api_key),
) -> Response:
    try:
        validate_conversation_id(conversation_id)
        store.delete_conversation(conversation_id)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Invalid conversation_id.") from exc
    except ConversationNotFound as exc:
        raise HTTPException(status_code=404, detail="Conversation not found.") from exc
    except ConversationStorageError as exc:
        raise HTTPException(status_code=503, detail="Conversation storage is unavailable.") from exc
    return Response(status_code=204)


@app.post("/ask")
async def ask(
    request: AskRequest,
    store: ConversationStore = Depends(get_conversation_store),
    rag: RagService = Depends(get_rag_service),
    llm: OpenRouterClient = Depends(get_openrouter_client),
    _: None = Depends(require_internal_api_key),
) -> dict[str, str | None]:
    if not request.question.strip():
        raise HTTPException(status_code=400, detail="question must not be empty.")
    if not request.company_id.strip():
        raise HTTPException(status_code=400, detail="company_id must not be empty.")

    history: list[dict[str, Any]] = []
    conversation_id = request.conversation_id
    if conversation_id is not None:
        try:
            validate_conversation_id(conversation_id)
            history = store.get_recent_messages(conversation_id)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail="Invalid conversation_id.") from exc
        except ConversationNotFound as exc:
            raise HTTPException(status_code=404, detail="Conversation not found.") from exc
        except ConversationStorageError as exc:
            raise HTTPException(
                status_code=503, detail="Conversation storage is unavailable."
            ) from exc

    standalone_question = request.question
    answer: str
    if history:
        try:
            rewrite = await llm.rewrite_question(request.question, history)
        except OpenRouterError as exc:
            raise HTTPException(status_code=502, detail="Question understanding failed.") from exc
        if rewrite["needs_clarification"]:
            answer = rewrite["clarification_question"]
            if conversation_id is not None:
                try:
                    store.save_exchange(conversation_id, request.question, answer)
                except ConversationNotFound as exc:
                    raise HTTPException(status_code=404, detail="Conversation not found.") from exc
                except ConversationStorageError as exc:
                    raise HTTPException(
                        status_code=503, detail="Conversation storage is unavailable."
                    ) from exc
            return {"answer": answer, "conversation_id": conversation_id}
        standalone_question = rewrite["standalone_question"]

    try:
        documents = rag.retrieve(standalone_question, request.company_id.strip())
    except EmbeddingAPIError as exc:
        raise HTTPException(status_code=exc.status_code, detail=str(exc)) from exc
    except (RuntimeError, ValueError, OSError) as exc:
        raise HTTPException(status_code=503, detail="Document retrieval is unavailable.") from exc

    if not documents:
        answer = NO_DOCUMENTS_ANSWER
    else:
        try:
            answer = await llm.answer_question(standalone_question, history, documents)
        except OpenRouterError as exc:
            raise HTTPException(status_code=502, detail="Answer generation failed.") from exc

    if conversation_id is not None:
        try:
            store.save_exchange(conversation_id, request.question, answer)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail="Message exceeds the maximum length.") from exc
        except ConversationNotFound as exc:
            raise HTTPException(status_code=404, detail="Conversation not found.") from exc
        except ConversationStorageError as exc:
            raise HTTPException(status_code=503, detail="Conversation storage is unavailable.") from exc

    return {"answer": answer, "conversation_id": conversation_id}
