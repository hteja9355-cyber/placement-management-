import json
import tempfile
import unittest

import chromadb
import httpx

from rag_service import (
    DEFAULT_EMBEDDING_BASE_URL,
    DEFAULT_EMBEDDING_MODEL,
    EmbeddingAPIError,
    RagService,
    chunk_text,
)


class FakeCollection:
    def __init__(self):
        self.added = None
        self.query_args = None
        self.documents = []
        self.metadata = {}
        self.deleted = []
        self.upserted = None
        self.records = []

    def count(self):
        return len(self.records)

    def add(self, **kwargs):
        self.added = kwargs
        self.documents.extend(kwargs["documents"])
        self.records.extend(
            {
                "id": record_id,
                "document": document,
                "metadata": metadata,
                "embedding": embedding,
            }
            for record_id, document, metadata, embedding in zip(
                kwargs["ids"],
                kwargs["documents"],
                kwargs["metadatas"],
                kwargs["embeddings"],
            )
        )

    def delete(self, **kwargs):
        self.deleted.append(kwargs)
        where = kwargs.get("where", {})
        self.records = [
            record
            for record in self.records
            if not all(record["metadata"].get(key) == value for key, value in where.items())
        ]

    def upsert(self, **kwargs):
        self.upserted = kwargs
        self.documents = list(kwargs["documents"])
        ids = set(kwargs["ids"])
        self.records = [record for record in self.records if record["id"] not in ids]
        self.records.extend(
            {
                "id": record_id,
                "document": document,
                "metadata": metadata,
                "embedding": embedding,
            }
            for record_id, document, metadata, embedding in zip(
                kwargs["ids"],
                kwargs["documents"],
                kwargs["metadatas"],
                kwargs["embeddings"],
            )
        )

    def query(self, **kwargs):
        self.query_args = kwargs
        where = kwargs.get("where", {})
        matching = [
            record["document"]
            for record in self.records
            if all(record["metadata"].get(key) == value for key, value in where.items())
        ]
        return {"documents": [matching[: kwargs["n_results"]]]}

    def modify(self, metadata):
        self.metadata = metadata


class RagServiceTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()

    def tearDown(self):
        self.temp_dir.cleanup()

    def make_service(self, handler, model="test/embedding-model", api_key="unit-test-key"):
        service = RagService(
            chroma_path=self.temp_dir.name,
            collection_name="test_company_docs",
            embedding_model_name=model,
            embedding_api_key=api_key,
            embedding_base_url="https://embeddings.example/v1",
            embedding_transport=httpx.MockTransport(handler),
        )
        service._collection = FakeCollection()
        return service

    @staticmethod
    def embedding_response(request, dimension=3):
        body = json.loads(request.content)
        return httpx.Response(
            200,
            json={
                "data": [
                    {"index": index, "embedding": [0.1] * dimension}
                    for index, _ in enumerate(body["input"])
                ]
            },
        )

    def test_chunking_respects_chunk_size_and_overlap(self):
        chunks = chunk_text("one two three four five six", chunk_size=12, overlap=3)

        self.assertTrue(all(len(chunk) <= 12 for chunk in chunks))
        self.assertGreater(len(chunks), 1)

    def test_successful_remote_embedding_generation(self):
        requests = []

        def handler(request):
            requests.append(request)
            return self.embedding_response(request)

        service = self.make_service(handler)

        vectors = service._embed(["Company policy", "Eligibility requirements"])

        self.assertEqual(len(vectors), 2)
        self.assertEqual(len(vectors[0]), 3)
        self.assertEqual(requests[0].url, "https://embeddings.example/v1/embeddings")
        self.assertEqual(requests[0].headers["Authorization"], "Bearer unit-test-key")
        self.assertEqual(
            json.loads(requests[0].content),
            {
                "model": "test/embedding-model",
                "input": ["Company policy", "Eligibility requirements"],
            },
        )

    def test_indexes_document_with_remote_embeddings(self):
        service = self.make_service(self.embedding_response)

        indexed_count = service.index_document(
            "company-101", "Minimum CGPA is 7.0. Package is listed separately."
        )

        self.assertEqual(indexed_count, 1)
        self.assertEqual(service._collection.added["metadatas"], [{"company_id": "company-101"}])
        self.assertEqual(len(service._collection.added["embeddings"][0]), 3)
        self.assertEqual(service._collection.metadata["embedding_dimension"], 3)

    def test_every_chunk_receives_the_normalized_company_id(self):
        service = self.make_service(self.embedding_response)

        indexed_count = service.index_document(" company-101 ", "policy " * 400)

        metadatas = service._collection.added["metadatas"]
        self.assertGreater(indexed_count, 1)
        self.assertEqual(len(metadatas), indexed_count)
        self.assertTrue(all(metadata == {"company_id": "company-101"} for metadata in metadatas))

    def test_source_document_indexing_replaces_chunks_with_stable_ids(self):
        service = self.make_service(self.embedding_response)
        text = "Minimum CGPA is 7.0. Package is listed separately."

        service.index_document("company-101", text, source_document_id="42")
        first_ids = service._collection.upserted["ids"]
        service.index_document("company-101", text, source_document_id="42")

        self.assertEqual(service._collection.deleted, [
            {"where": {"source_document_id": "42"}},
            {"where": {"source_document_id": "42"}},
        ])
        self.assertEqual(service._collection.upserted["ids"], first_ids)
        self.assertEqual(
            service._collection.upserted["metadatas"],
            [{"company_id": "company-101", "source_document_id": "42"}],
        )

    def test_query_embedding_uses_same_model_and_company_filter(self):
        requests = []

        def handler(request):
            requests.append(json.loads(request.content))
            return self.embedding_response(request)

        service = self.make_service(handler)
        service.index_document("company-101", "Minimum CGPA is 7.0.")

        documents = service.retrieve("What is the minimum CGPA?", "company-101")

        self.assertEqual(documents, ["Minimum CGPA is 7.0."])
        self.assertEqual([body["model"] for body in requests], ["test/embedding-model"] * 2)
        self.assertEqual(requests[1]["input"], ["What is the minimum CGPA?"])
        self.assertEqual(
            service._collection.query_args["where"],
            {"company_id": "company-101"},
        )

    def test_company_filter_returns_only_matching_company_and_never_falls_back(self):
        service = self.make_service(self.embedding_response)
        service.index_document("company-A", "Company A package is 20 LPA.")
        service.index_document("company-B", "Company B package is 30 LPA.")

        company_a_documents = service.retrieve("What is the package?", "company-A")
        company_b_documents = service.retrieve("What is the package?", "company-B")
        no_match_documents = service.retrieve("What is the package?", "company-C")

        self.assertEqual(company_a_documents, ["Company A package is 20 LPA."])
        self.assertEqual(company_b_documents, ["Company B package is 30 LPA."])
        self.assertEqual(no_match_documents, [])
        self.assertEqual(service._collection.query_args["where"], {"company_id": "company-C"})

    def test_persistent_chroma_retrieval_isolated_between_companies(self):
        def company_embedding_response(request):
            body = json.loads(request.content)
            embeddings = []
            for index, text in enumerate(body["input"]):
                normalized = text.lower()
                if "company a" in normalized:
                    vector = [1.0, 0.0, 0.0]
                elif "company b" in normalized:
                    vector = [0.0, 1.0, 0.0]
                else:
                    vector = [0.0, 0.0, 1.0]
                embeddings.append({"index": index, "embedding": vector})
            return httpx.Response(200, json={"data": embeddings})

        chroma_client = chromadb.PersistentClient(path=self.temp_dir.name)
        service = RagService(
            chroma_path=self.temp_dir.name,
            collection_name="company_filter_test",
            embedding_model_name="test/embedding-model",
            embedding_api_key="unit-test-key",
            embedding_base_url="https://embeddings.example/v1",
            embedding_transport=httpx.MockTransport(company_embedding_response),
        )
        service._collection = chroma_client.get_or_create_collection(
            service.collection_name,
            metadata=service._collection_identity,
        )
        try:
            service.index_document("company-A", "Company A offers a 20 LPA package.")
            service.index_document("company-B", "Company B offers a 30 LPA package.")

            company_a_documents = service.retrieve("What does Company A offer?", "company-A")
            company_b_documents = service.retrieve("What does Company B offer?", "company-B")
            unmatched_documents = service.retrieve("What does Company A offer?", "company-C")

            self.assertEqual(company_a_documents, ["Company A offers a 20 LPA package."])
            self.assertEqual(company_b_documents, ["Company B offers a 30 LPA package."])
            self.assertEqual(unmatched_documents, [])
        finally:
            service._collection = None
            chroma_client.close()

    def test_document_deletion_removes_only_its_chunks_and_is_idempotent(self):
        def fixed_embedding_response(request):
            body = json.loads(request.content)
            return httpx.Response(
                200,
                json={
                    "data": [
                        {"index": index, "embedding": [0.1, 0.2, 0.3]}
                        for index, _ in enumerate(body["input"])
                    ]
                },
            )

        chroma_client = chromadb.PersistentClient(path=self.temp_dir.name)
        transport = httpx.MockTransport(fixed_embedding_response)
        service = RagService(
            chroma_path=self.temp_dir.name,
            collection_name="document_deletion_test",
            embedding_model_name="test/embedding-model-v1",
            embedding_api_key="unit-test-key",
            embedding_base_url="https://embeddings.example/v1",
            embedding_transport=transport,
        )
        service._chroma_client = chroma_client
        service._collection = chroma_client.get_or_create_collection(
            service.collection_name,
            metadata=service._collection_identity,
        )
        second_model_service = RagService(
            chroma_path=self.temp_dir.name,
            collection_name="document_deletion_test",
            embedding_model_name="test/embedding-model-v2",
            embedding_api_key="unit-test-key",
            embedding_base_url="https://embeddings.example/v1",
            embedding_transport=transport,
        )
        second_model_service._chroma_client = chroma_client
        second_model_service._collection = chroma_client.get_or_create_collection(
            second_model_service.collection_name,
            metadata=second_model_service._collection_identity,
        )
        try:
            deleted_chunk_count = service.index_document(
                "company-A",
                "Company A document to delete. " * 120,
                source_document_id="42",
            )
            service.index_document(
                "company-A", "Company A other policy remains.", source_document_id="43"
            )
            service.index_document(
                "company-B", "Company B policy remains.", source_document_id="44"
            )
            second_model_service.index_document(
                "company-A", "Company A old model chunk.", source_document_id="42"
            )

            self.assertGreater(deleted_chunk_count, 1)
            service.delete_document("42")
            service.delete_document("42")

            for indexed_collection in (
                service._collection,
                second_model_service._collection,
            ):
                self.assertEqual(
                    indexed_collection.get(where={"source_document_id": "42"})["ids"],
                    [],
                )
            self.assertTrue(service._collection.get(where={"source_document_id": "43"})["ids"])
            self.assertTrue(service._collection.get(where={"source_document_id": "44"})["ids"])
            self.assertEqual(
                service.retrieve("A policy", "company-A"),
                ["Company A other policy remains."],
            )
            self.assertEqual(
                service.retrieve("B policy", "company-B"),
                ["Company B policy remains."],
            )
        finally:
            service._collection = None
            second_model_service._collection = None
            service._chroma_client = None
            second_model_service._chroma_client = None
            chroma_client.close()

    def test_company_id_is_normalized_and_validated_before_storage_or_retrieval(self):
        service = self.make_service(self.embedding_response)

        service.index_document(" company-101 ", "Company policy.")

        self.assertEqual(
            service._collection.added["metadatas"],
            [{"company_id": "company-101"}],
        )
        self.assertEqual(service.retrieve("policy?", " company-101 "), ["Company policy."])

        for invalid_company_id in ("", "  ", "x" * 129, None):
            with self.subTest(company_id=invalid_company_id):
                with self.assertRaises(ValueError):
                    service.retrieve("policy?", invalid_company_id)

    def test_rejects_vectors_with_inconsistent_dimensions(self):
        def handler(request):
            body = json.loads(request.content)
            return httpx.Response(
                200,
                json={
                    "data": [
                        {"index": index, "embedding": [0.1] * (2 + index)}
                        for index, _ in enumerate(body["input"])
                    ]
                },
            )

        service = self.make_service(handler)

        with self.assertRaisesRegex(EmbeddingAPIError, "inconsistent dimensions"):
            service._embed(["first", "second"])

    def test_rejects_wrong_dimension_for_selected_default_model(self):
        service = self.make_service(
            lambda request: self.embedding_response(request, dimension=3),
            model=DEFAULT_EMBEDDING_MODEL,
        )

        with self.assertRaisesRegex(EmbeddingAPIError, "unexpected dimension"):
            service._embed(["a text chunk"])

    def test_rejects_dimension_mismatch_with_existing_collection(self):
        service = self.make_service(self.embedding_response)
        service._embedding_dimension = 4

        with self.assertRaisesRegex(EmbeddingAPIError, "differs from the selected Chroma"):
            service._embed(["query"])

    def test_model_change_uses_a_separate_collection(self):
        first = self.make_service(self.embedding_response, model="provider/model-v1")
        second = self.make_service(self.embedding_response, model="provider/model-v2")

        self.assertNotEqual(first.collection_name, second.collection_name)

    def test_missing_api_key_returns_safe_error(self):
        service = self.make_service(self.embedding_response, api_key="")

        with self.assertRaisesRegex(EmbeddingAPIError, "EMBEDDING_API_KEY is not configured"):
            service._embed(["text"])

    def test_handles_invalid_key_unsupported_model_and_rate_limit(self):
        cases = [
            (401, 503, "rejected EMBEDDING_API_KEY"),
            (400, 502, "rejected the configured model or input"),
            (404, 502, "rejected the configured model or input"),
            (429, 503, "rate limit"),
        ]
        for provider_status, expected_status, expected_detail in cases:
            with self.subTest(provider_status=provider_status):
                service = self.make_service(
                    lambda request: httpx.Response(
                        provider_status,
                        text="provider internals and document contents",
                    )
                )
                with self.assertRaises(EmbeddingAPIError) as raised:
                    service._embed(["text"])
                self.assertEqual(raised.exception.status_code, expected_status)
                self.assertIn(expected_detail, str(raised.exception))
                self.assertNotIn("provider internals", str(raised.exception))

    def test_handles_network_errors_and_timeouts(self):
        def network_failure(request):
            raise httpx.ConnectError("sensitive request data")

        def timeout(request):
            raise httpx.ReadTimeout("sensitive request data")

        for handler, expected_status, expected_detail in [
            (network_failure, 502, "could not be reached"),
            (timeout, 504, "timed out"),
        ]:
            with self.subTest(expected_status=expected_status):
                service = self.make_service(handler)
                with self.assertRaises(EmbeddingAPIError) as raised:
                    service._embed(["text"])
                self.assertEqual(raised.exception.status_code, expected_status)
                self.assertNotIn("sensitive request data", str(raised.exception))

    def test_rejects_invalid_embedding_response(self):
        handlers = [
            lambda request: httpx.Response(200, text="not JSON"),
            lambda request: httpx.Response(200, json={"data": []}),
            lambda request: httpx.Response(
                200,
                json={"data": [{"index": 0, "embedding": [0.1, "invalid"]}]},
            ),
        ]
        for handler in handlers:
            with self.subTest(handler=handler):
                service = self.make_service(handler)
                with self.assertRaises(EmbeddingAPIError):
                    service._embed(["text"])

    def test_openrouter_default_configuration_matches_documented_endpoint(self):
        service = RagService(embedding_api_key="test-key")

        self.assertEqual(service.embedding_base_url, DEFAULT_EMBEDDING_BASE_URL)
        self.assertEqual(service.embedding_model_name, DEFAULT_EMBEDDING_MODEL)
        self.assertIn("_emb_", service.collection_name)

    def test_index_failure_does_not_store_partial_vectors(self):
        service = self.make_service(lambda request: httpx.Response(429))

        with self.assertRaises(EmbeddingAPIError):
            service.index_document("company-101", "A company policy.")

        self.assertEqual(service._collection.documents, [])


if __name__ == "__main__":
    unittest.main()
