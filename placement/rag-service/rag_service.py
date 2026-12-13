import hashlib
import math
import os
import uuid
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

import httpx


DEFAULT_CHUNK_SIZE = 1000
DEFAULT_CHUNK_OVERLAP = 150
DEFAULT_EMBEDDING_BASE_URL = "https://openrouter.ai/api/v1"
DEFAULT_EMBEDDING_MODEL = "openai/text-embedding-3-small"
DEFAULT_EMBEDDING_TIMEOUT_SECONDS = 30.0
DEFAULT_EMBEDDING_BATCH_SIZE = 64
MAX_COMPANY_ID_LENGTH = 128
KNOWN_EMBEDDING_DIMENSIONS = {DEFAULT_EMBEDDING_MODEL: 1536}


class EmbeddingAPIError(RuntimeError):
    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


class DocumentDeletionError(RuntimeError):
    pass


def _normalize_company_id(company_id: str) -> str:
    if not isinstance(company_id, str) or len(company_id) > MAX_COMPANY_ID_LENGTH:
        raise ValueError("company_id must contain 1 to 128 characters.")
    normalized = company_id.strip()
    if not normalized:
        raise ValueError("company_id must not be empty.")
    return normalized


def _normalize_source_document_id(source_document_id: str) -> str:
    if not isinstance(source_document_id, str) or len(source_document_id) > 128:
        raise ValueError("source_document_id must contain 1 to 128 characters.")
    normalized = source_document_id.strip()
    if not normalized:
        raise ValueError("source_document_id must contain 1 to 128 characters.")
    return normalized


def chunk_text(
    text: str, chunk_size: int = DEFAULT_CHUNK_SIZE, overlap: int = DEFAULT_CHUNK_OVERLAP
) -> list[str]:
    if chunk_size < 1 or overlap < 0 or overlap >= chunk_size:
        raise ValueError("Chunk overlap must be non-negative and smaller than chunk size.")

    normalized = " ".join(text.split())
    chunks: list[str] = []
    start = 0
    while start < len(normalized):
        end = min(start + chunk_size, len(normalized))
        if end < len(normalized):
            boundary = normalized.rfind(" ", start + chunk_size // 2, end)
            if boundary > start:
                end = boundary
        chunk = normalized[start:end].strip()
        if chunk:
            chunks.append(chunk)
        if end >= len(normalized):
            break
        start = max(start + 1, end - overlap)
    return chunks


class RagService:
    def __init__(
        self,
        chroma_path: str | Path | None = None,
        collection_name: str | None = None,
        embedding_model_name: str | None = None,
        result_limit: int | None = None,
        embedding_api_key: str | None = None,
        embedding_base_url: str | None = None,
        embedding_transport: httpx.BaseTransport | None = None,
        embedding_timeout: float | None = None,
    ) -> None:
        self.chroma_path = str(
            chroma_path
            or os.getenv(
                "CHROMA_PERSIST_DIRECTORY",
                str(Path(__file__).resolve().parent / "chroma_db"),
            )
        )
        self.base_collection_name = collection_name or os.getenv(
            "CHROMA_COLLECTION_NAME", "company_documents"
        )
        self.embedding_api_key = (
            embedding_api_key
            if embedding_api_key is not None
            else os.getenv("EMBEDDING_API_KEY", "")
        ).strip()
        self.embedding_base_url = (
            embedding_base_url
            or os.getenv("EMBEDDING_BASE_URL")
            or DEFAULT_EMBEDDING_BASE_URL
        ).rstrip("/")
        self.embedding_model_name = (
            embedding_model_name
            or os.getenv("EMBEDDING_MODEL")
            or DEFAULT_EMBEDDING_MODEL
        )
        timeout_setting = (
            embedding_timeout
            if embedding_timeout is not None
            else os.getenv(
                "EMBEDDING_TIMEOUT_SECONDS",
                str(DEFAULT_EMBEDDING_TIMEOUT_SECONDS),
            )
        )
        try:
            self.embedding_timeout = float(timeout_setting)
        except (TypeError, ValueError) as exc:
            raise EmbeddingAPIError(
                "EMBEDDING_TIMEOUT_SECONDS must be a positive number.",
                status_code=500,
            ) from exc
        if not math.isfinite(self.embedding_timeout) or self.embedding_timeout <= 0:
            raise EmbeddingAPIError(
                "EMBEDDING_TIMEOUT_SECONDS must be a positive number.",
                status_code=500,
            )
        self._validate_base_url()
        identity = f"{self.embedding_base_url}\0{self.embedding_model_name}"
        self.embedding_fingerprint = hashlib.sha256(identity.encode("utf-8")).hexdigest()[:12]
        self.collection_name = (
            f"{self.base_collection_name[:40]}_emb_{self.embedding_fingerprint}"
        )
        self.embedding_transport = embedding_transport
        self.result_limit = result_limit or int(os.getenv("RAG_RESULT_LIMIT", "5"))
        self._collection = None
        self._chroma_client = None
        self._embedding_dimension: int | None = None

    def _validate_base_url(self) -> None:
        parsed = urlsplit(self.embedding_base_url)
        if (
            parsed.scheme not in {"http", "https"}
            or not parsed.netloc
            or parsed.username
            or parsed.password
            or parsed.query
            or parsed.fragment
        ):
            raise EmbeddingAPIError(
                "EMBEDDING_BASE_URL must be an HTTP(S) base URL without credentials or query parameters.",
                status_code=500,
            )

    @property
    def _collection_identity(self) -> dict[str, str]:
        return {
            "embedding_base_url": self.embedding_base_url,
            "embedding_model": self.embedding_model_name,
            "embedding_fingerprint": self.embedding_fingerprint,
        }

    def _get_collection(self) -> Any:
        if self._collection is None:
            client = self._get_chroma_client()
            collection = client.get_or_create_collection(
                self.collection_name,
                metadata=self._collection_identity,
            )
            metadata = collection.metadata or {}
            identity_matches = all(
                metadata.get(key) == value
                for key, value in self._collection_identity.items()
            )
            if not identity_matches:
                if collection.count():
                    raise EmbeddingAPIError(
                        "The selected Chroma collection has different embedding metadata; "
                        "existing vectors were preserved.",
                        status_code=409,
                    )
                collection.modify(metadata={**metadata, **self._collection_identity})
                metadata = collection.metadata or self._collection_identity
            dimension = metadata.get("embedding_dimension")
            if dimension is not None:
                if not isinstance(dimension, int) or dimension < 1:
                    raise EmbeddingAPIError(
                        "The Chroma collection has invalid embedding dimension metadata.",
                        status_code=409,
                    )
                self._embedding_dimension = dimension
            elif collection.count():
                raise EmbeddingAPIError(
                    "The Chroma collection contains unversioned vectors. "
                    "Use a new collection name and re-index documents; existing vectors were preserved.",
                    status_code=409,
                )
            self._collection = collection
        return self._collection

    def _get_chroma_client(self) -> Any:
        if self._chroma_client is None:
            import chromadb

            self._chroma_client = chromadb.PersistentClient(path=self.chroma_path)
        return self._chroma_client

    def _embed(self, texts: list[str]) -> list[list[float]]:
        if not self.embedding_api_key:
            raise EmbeddingAPIError(
                "EMBEDDING_API_KEY is not configured.",
                status_code=503,
            )
        vectors: list[list[float]] = []
        try:
            batch_size = int(
                os.getenv("EMBEDDING_BATCH_SIZE", str(DEFAULT_EMBEDDING_BATCH_SIZE))
            )
        except ValueError as exc:
            raise EmbeddingAPIError(
                "EMBEDDING_BATCH_SIZE must be a positive integer.",
                status_code=500,
            ) from exc
        if batch_size < 1:
            raise EmbeddingAPIError(
                "EMBEDDING_BATCH_SIZE must be a positive integer.",
                status_code=500,
            )
        for start in range(0, len(texts), batch_size):
            batch = texts[start : start + batch_size]
            vectors.extend(self._embed_batch(batch))
        if not vectors:
            return vectors

        dimensions = {len(vector) for vector in vectors}
        if len(dimensions) != 1:
            raise EmbeddingAPIError(
                "The embedding provider returned vectors with inconsistent dimensions."
            )
        dimension = dimensions.pop()
        known_dimension = KNOWN_EMBEDDING_DIMENSIONS.get(self.embedding_model_name)
        if known_dimension is not None and dimension != known_dimension:
            raise EmbeddingAPIError(
                "The embedding provider returned an unexpected dimension for the configured model."
            )
        if self._embedding_dimension is not None and dimension != self._embedding_dimension:
            raise EmbeddingAPIError(
                "The embedding dimension differs from the selected Chroma collection. "
                "Use a new collection and re-index documents.",
                status_code=409,
            )
        return vectors

    def _embed_batch(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []
        try:
            with httpx.Client(
                timeout=self.embedding_timeout,
                transport=self.embedding_transport,
            ) as client:
                response = client.post(
                    f"{self.embedding_base_url}/embeddings",
                    headers={"Authorization": f"Bearer {self.embedding_api_key}"},
                    json={"model": self.embedding_model_name, "input": texts},
                )
        except httpx.TimeoutException as exc:
            raise EmbeddingAPIError(
                "The embedding provider request timed out.",
                status_code=504,
            ) from exc
        except httpx.RequestError as exc:
            raise EmbeddingAPIError(
                "The embedding provider could not be reached.",
                status_code=502,
            ) from exc

        if response.status_code in (401, 403):
            raise EmbeddingAPIError(
                "The embedding provider rejected EMBEDDING_API_KEY.",
                status_code=503,
            )
        if response.status_code == 429:
            raise EmbeddingAPIError(
                "The embedding provider rate limit was reached; retry later.",
                status_code=503,
            )
        if response.status_code in (400, 404, 422):
            raise EmbeddingAPIError(
                "The embedding provider rejected the configured model or input.",
                status_code=502,
            )
        if response.status_code == 408:
            raise EmbeddingAPIError(
                "The embedding provider request timed out.",
                status_code=504,
            )
        if response.status_code >= 500:
            raise EmbeddingAPIError(
                "The embedding provider is temporarily unavailable.",
                status_code=502,
            )
        if not response.is_success:
            raise EmbeddingAPIError(
                "The embedding provider returned an unexpected error."
            )

        try:
            payload = response.json()
        except ValueError as exc:
            raise EmbeddingAPIError(
                "The embedding provider returned invalid JSON."
            ) from exc
        items = payload.get("data") if isinstance(payload, dict) else None
        if not isinstance(items, list) or len(items) != len(texts):
            raise EmbeddingAPIError(
                "The embedding provider returned an invalid number of vectors."
            )

        indexed_items: list[tuple[int, dict[str, Any]]] = []
        indexes = [item.get("index") for item in items if isinstance(item, dict)]
        if len(indexes) != len(items):
            raise EmbeddingAPIError("The embedding provider returned an invalid vector.")
        if all(index is None for index in indexes):
            indexed_items = list(enumerate(items))
        elif (
            all(isinstance(index, int) and not isinstance(index, bool) for index in indexes)
            and sorted(indexes) == list(range(len(texts)))
        ):
            indexed_items = sorted(
                ((item["index"], item) for item in items),
                key=lambda indexed: indexed[0],
            )
        else:
            raise EmbeddingAPIError(
                "The embedding provider returned invalid vector indexes."
            )

        vectors: list[list[float]] = []
        for _, item in indexed_items:
            raw_vector = item.get("embedding")
            if not isinstance(raw_vector, list) or not raw_vector:
                raise EmbeddingAPIError(
                    "The embedding provider returned an invalid vector."
                )
            if any(
                isinstance(value, bool) or not isinstance(value, (int, float))
                for value in raw_vector
            ):
                raise EmbeddingAPIError(
                    "The embedding provider returned non-numeric vector values."
                )
            try:
                vector = [float(value) for value in raw_vector]
            except (OverflowError, ValueError) as exc:
                raise EmbeddingAPIError(
                    "The embedding provider returned invalid vector values."
                ) from exc
            if not all(math.isfinite(value) for value in vector):
                raise EmbeddingAPIError(
                    "The embedding provider returned non-finite vector values."
                )
            vectors.append(vector)
        dimensions = {len(vector) for vector in vectors}
        if len(dimensions) != 1:
            raise EmbeddingAPIError(
                "The embedding provider returned vectors with inconsistent dimensions."
            )
        return vectors

    def _record_dimension(self, collection: Any, vectors: list[list[float]]) -> None:
        if not vectors:
            raise EmbeddingAPIError("No embedding vectors were returned.")
        dimension = len(vectors[0])
        if self._embedding_dimension is not None:
            if dimension != self._embedding_dimension:
                raise EmbeddingAPIError(
                    "The embedding dimension differs from the selected Chroma collection. "
                    "Use a new collection and re-index documents.",
                    status_code=409,
                )
            return
        metadata = collection.metadata or {}
        collection.modify(metadata={**metadata, "embedding_dimension": dimension})
        self._embedding_dimension = dimension

    def index_document(
        self, company_id: str, text: str, source_document_id: str | None = None
    ) -> int:
        company_id = _normalize_company_id(company_id)
        if source_document_id is not None:
            source_document_id = _normalize_source_document_id(source_document_id)
        chunks = chunk_text(text)
        if not chunks:
            raise ValueError("The PDF contains no extractable text.")
        embeddings = self._embed(chunks)
        collection = self._get_collection()
        self._record_dimension(collection, embeddings)
        if source_document_id is not None:
            collection.delete(where={"source_document_id": source_document_id})
            ids = [
                hashlib.sha256(f"{source_document_id}:{index}".encode("utf-8")).hexdigest()
                for index in range(len(chunks))
            ]
            collection.upsert(
                ids=ids,
                documents=chunks,
                embeddings=embeddings,
                metadatas=[
                    {
                        "company_id": company_id,
                        "source_document_id": source_document_id,
                    }
                    for _ in chunks
                ],
            )
            return len(chunks)
        collection.add(
            ids=[uuid.uuid4().hex for _ in chunks],
            documents=chunks,
            embeddings=embeddings,
            metadatas=[{"company_id": company_id} for _ in chunks],
        )
        return len(chunks)

    def delete_document(self, source_document_id: str) -> None:
        source_document_id = _normalize_source_document_id(source_document_id)
        from chromadb.errors import ChromaError

        collection_prefix = f"{self.base_collection_name[:40]}_emb_"
        try:
            client = self._get_chroma_client()
            collections = client.list_collections()
            for collection in collections:
                collection_name = (
                    collection if isinstance(collection, str) else collection.name
                )
                if (
                    collection_name == self.base_collection_name
                    or collection_name.startswith(collection_prefix)
                ):
                    client.get_collection(collection_name).delete(
                        where={"source_document_id": source_document_id}
                    )
        except ChromaError as exc:
            raise DocumentDeletionError(
                "The document index is unavailable for deletion."
            ) from exc

    def retrieve(self, question: str, company_id: str) -> list[str]:
        company_id = _normalize_company_id(company_id)
        collection = self._get_collection()
        if collection.count() == 0:
            return []
        embeddings = self._embed([question])
        self._record_dimension(collection, embeddings)
        result = collection.query(
            query_embeddings=embeddings,
            n_results=self.result_limit,
            where={"company_id": company_id},
            include=["documents"],
        )
        documents = result.get("documents") or [[]]
        return documents[0] if documents else []
