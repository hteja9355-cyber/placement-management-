import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import httpx
import pymupdf
from fastapi.testclient import TestClient

from conversation_store import ConversationStore
from main import app, get_conversation_store, get_openrouter_client, get_rag_service
from openrouter_client import OpenRouterClient
from rag_service import DocumentDeletionError, EmbeddingAPIError, RagService


TEST_INTERNAL_API_KEY = "test-internal-api-key"


class FakeRagService:
    def __init__(self, documents=None):
        self.documents = documents or []
        self.retrieval_calls = []
        self.index_calls = []
        self.deletion_calls = []

    def retrieve(self, question, company_id):
        self.retrieval_calls.append((question, company_id))
        return self.documents

    def index_document(self, company_id, text, source_document_id=None):
        self.index_calls.append((company_id, text, source_document_id))
        return 1

    def delete_document(self, source_document_id):
        self.deletion_calls.append(source_document_id)


class FakeOpenRouterClient:
    async def rewrite_question(self, question, history):
        return {
            "standalone_question": question,
            "needs_clarification": False,
            "clarification_question": "",
        }

    async def answer_question(self, question, history, documents):
        return f"Answer supported by {documents[0]}"


class ConversationTestBase(unittest.TestCase):
    def setUp(self):
        self.environment = patch.dict(
            os.environ, {"RAG_INTERNAL_API_KEY": TEST_INTERNAL_API_KEY}
        )
        self.environment.start()
        self.temp_dir = tempfile.TemporaryDirectory()
        self.database_path = Path(self.temp_dir.name) / "conversations.sqlite3"
        self.store = ConversationStore(self.database_path)
        self.rag = FakeRagService(["A retrieved company policy chunk."])
        self.llm = FakeOpenRouterClient()
        app.dependency_overrides[get_conversation_store] = lambda: self.store
        app.dependency_overrides[get_rag_service] = lambda: self.rag
        app.dependency_overrides[get_openrouter_client] = lambda: self.llm
        self.client = TestClient(
            app, headers={"X-Internal-API-Key": TEST_INTERNAL_API_KEY}
        )

    def tearDown(self):
        app.dependency_overrides.clear()
        self.client.close()
        self.temp_dir.cleanup()
        self.environment.stop()

    def create_conversation(self):
        response = self.client.post("/conversations")
        self.assertEqual(response.status_code, 201)
        return response.json()["conversation_id"]


class ConversationApiTests(ConversationTestBase):
    def test_creates_conversation_with_timestamps(self):
        response = self.client.post("/conversations")

        self.assertEqual(response.status_code, 201)
        self.assertRegex(response.json()["conversation_id"], r"^[0-9a-f]{32}$")
        self.assertIn("created_at", response.json())
        self.assertIn("updated_at", response.json())

    def test_saves_and_retrieves_exchange_chronologically(self):
        conversation_id = self.create_conversation()
        response = self.client.post(
            "/ask",
            json={
                "question": "What is the policy?",
                "company_id": "company-101",
                "conversation_id": conversation_id,
            },
        )
        self.assertEqual(response.status_code, 200)

        history = self.client.get(f"/conversations/{conversation_id}/history")
        self.assertEqual(history.status_code, 200)
        messages = history.json()["messages"]
        self.assertEqual([message["role"] for message in messages], ["user", "assistant"])
        self.assertEqual(messages[0]["content"], "What is the policy?")
        self.assertEqual(messages[1]["content"], response.json()["answer"])
        self.assertLessEqual(messages[0]["timestamp"], messages[1]["timestamp"])

    def test_deletes_only_selected_conversation_and_messages(self):
        selected_id = self.create_conversation()
        other_id = self.create_conversation()
        self.store.save_exchange(selected_id, "Selected question", "Selected answer")
        self.store.save_exchange(other_id, "Other question", "Other answer")

        response = self.client.delete(f"/conversations/{selected_id}")

        self.assertEqual(response.status_code, 204)
        self.assertEqual(
            self.client.get(f"/conversations/{selected_id}/history").status_code, 404
        )
        remaining = self.client.get(f"/conversations/{other_id}/history")
        self.assertEqual(remaining.status_code, 200)
        self.assertEqual(len(remaining.json()["messages"]), 2)

    def test_unknown_conversation_returns_not_found(self):
        unknown_id = "0123456789abcdef0123456789abcdef"

        self.assertEqual(
            self.client.get(f"/conversations/{unknown_id}/history").status_code, 404
        )
        self.assertEqual(self.client.delete(f"/conversations/{unknown_id}").status_code, 404)
        response = self.client.post(
            "/ask",
            json={
                "question": "A question",
                "company_id": "company-101",
                "conversation_id": unknown_id,
            },
        )
        self.assertEqual(response.status_code, 404)

    def test_rejects_malformed_conversation_id(self):
        response = self.client.get("/conversations/not-a-uuid/history")

        self.assertEqual(response.status_code, 400)
        self.assertNotIn("sqlite", response.text.lower())

    def test_history_persists_after_store_is_recreated(self):
        conversation_id = self.create_conversation()
        self.store.save_exchange(conversation_id, "Question", "Answer")

        restarted_store = ConversationStore(self.database_path)

        self.assertEqual(
            [message["content"] for message in restarted_store.get_history(conversation_id)["messages"]],
            ["Question", "Answer"],
        )

    def test_recent_history_is_limited_and_chronological(self):
        conversation_id = self.create_conversation()
        limited_store = ConversationStore(self.database_path, history_limit=2)
        limited_store.save_exchange(conversation_id, "First question", "First answer")
        limited_store.save_exchange(conversation_id, "Second question", "Second answer")

        recent = limited_store.get_recent_messages(conversation_id)

        self.assertEqual(
            [message["content"] for message in recent],
            ["Second question", "Second answer"],
        )

    def test_rejects_question_longer_than_message_limit(self):
        response = self.client.post(
            "/ask",
            json={
                "question": "q" * 4001,
                "company_id": "company-101",
            },
        )

        self.assertEqual(response.status_code, 422)

    def test_ask_requires_company_id_within_existing_contract(self):
        missing_company = self.client.post(
            "/ask",
            json={"question": "What is the policy?"},
        )
        blank_company = self.client.post(
            "/ask",
            json={"question": "What is the policy?", "company_id": "   "},
        )
        oversized_company = self.client.post(
            "/ask",
            json={"question": "What is the policy?", "company_id": "x" * 129},
        )

        self.assertEqual(missing_company.status_code, 422)
        self.assertEqual(blank_company.status_code, 400)
        self.assertEqual(oversized_company.status_code, 422)
        self.assertEqual(self.rag.retrieval_calls, [])

    def test_indexes_company_pdf(self):
        document = pymupdf.open()
        document.new_page().insert_text((72, 72), "Company placement policy")
        pdf_bytes = document.tobytes()
        document.close()

        response = self.client.post(
            "/documents/index",
            data={"company_id": "company-101"},
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )

        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.json(), {"company_id": "company-101", "chunk_count": 1})

    def test_index_requires_company_id_within_existing_contract(self):
        document = pymupdf.open()
        document.new_page().insert_text((72, 72), "Company placement policy")
        pdf_bytes = document.tobytes()
        document.close()

        missing_company = self.client.post(
            "/documents/index",
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )
        blank_company = self.client.post(
            "/documents/index",
            data={"company_id": "   "},
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )
        oversized_company = self.client.post(
            "/documents/index",
            data={"company_id": "x" * 129},
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )

        self.assertEqual(missing_company.status_code, 422)
        self.assertEqual(blank_company.status_code, 400)
        self.assertEqual(oversized_company.status_code, 422)
        self.assertEqual(self.rag.index_calls, [])

    def test_indexed_document_deletion_is_idempotent_and_validates_identifier(self):
        first_response = self.client.delete("/documents/42/index")
        repeated_response = self.client.delete("/documents/42/index")
        invalid_response = self.client.delete(f"/documents/{'x' * 129}/index")

        self.assertEqual(first_response.status_code, 204)
        self.assertEqual(repeated_response.status_code, 204)
        self.assertEqual(invalid_response.status_code, 422)
        self.assertEqual(self.rag.deletion_calls, ["42", "42"])

    def test_document_index_deletion_failure_returns_safe_service_unavailable(self):
        def fail_deletion(source_document_id):
            raise DocumentDeletionError("private Chroma error")

        self.rag.delete_document = fail_deletion

        response = self.client.delete("/documents/42/index")

        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.json(), {"detail": "Document index deletion is unavailable."})
        self.assertNotIn("private Chroma error", response.text)

    def test_index_request_passes_optional_source_document_id(self):
        document = pymupdf.open()
        document.new_page().insert_text((72, 72), "Company placement policy")
        pdf_bytes = document.tobytes()
        document.close()

        response = self.client.post(
            "/documents/index",
            data={"company_id": "company-101", "source_document_id": "42"},
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )

        self.assertEqual(response.status_code, 201)
        self.assertEqual(len(self.rag.index_calls), 1)
        self.assertEqual(self.rag.index_calls[0][0], "company-101")
        self.assertEqual(self.rag.index_calls[0][2], "42")

    def test_embedding_provider_error_is_returned_without_internal_details(self):
        document = pymupdf.open()
        document.new_page().insert_text((72, 72), "Company placement policy")
        pdf_bytes = document.tobytes()
        document.close()

        def fail_index(company_id, text):
            raise EmbeddingAPIError(
                "The embedding provider rate limit was reached; retry later.",
                status_code=503,
            )

        self.rag.index_document = fail_index
        response = self.client.post(
            "/documents/index",
            data={"company_id": "company-101"},
            files={"file": ("policy.pdf", pdf_bytes, "application/pdf")},
        )

        self.assertEqual(response.status_code, 503)
        self.assertIn("rate limit", response.json()["detail"])
        self.assertNotIn("api key", response.json()["detail"].lower())


class AskBehaviorTests(ConversationTestBase):
    def test_company_filtered_chroma_context_is_the_only_context_sent_to_llm(self):
        def embedding_handler(request):
            payload = json.loads(request.content)
            return httpx.Response(
                200,
                json={
                    "data": [
                        {"index": index, "embedding": [0.1, 0.2, 0.3]}
                        for index, _ in enumerate(payload["input"])
                    ]
                },
            )

        chroma_path = Path(self.temp_dir.name) / "chroma"
        rag = RagService(
            chroma_path=chroma_path,
            collection_name="assistant_company_context",
            embedding_model_name="test/embedding-model",
            embedding_api_key="test-key",
            embedding_base_url="https://embeddings.example/v1",
            embedding_transport=httpx.MockTransport(embedding_handler),
        )

        captured_contexts = []

        class ContextCapturingLLM:
            async def rewrite_question(self, question, history):
                raise AssertionError("Standalone questions must not be rewritten.")

            async def answer_question(self, question, history, documents):
                captured_contexts.append(list(documents))
                return "Answer based on retrieved documents."

        llm = ContextCapturingLLM()
        app.dependency_overrides[get_rag_service] = lambda: rag
        app.dependency_overrides[get_openrouter_client] = lambda: llm
        try:
            rag.index_document("company-A", "Company A offers a 20 LPA package.")
            rag.index_document("company-B", "Company B offers a 30 LPA package.")

            company_a_response = self.client.post(
                "/ask",
                json={"question": "What package?", "company_id": "company-A"},
            )
            company_b_response = self.client.post(
                "/ask",
                json={"question": "What package?", "company_id": "company-B"},
            )
            unmatched_response = self.client.post(
                "/ask",
                json={"question": "What package?", "company_id": "company-C"},
            )

            self.assertEqual(company_a_response.status_code, 200)
            self.assertEqual(company_b_response.status_code, 200)
            self.assertEqual(unmatched_response.status_code, 200)
            self.assertEqual(
                captured_contexts,
                [
                    ["Company A offers a 20 LPA package."],
                    ["Company B offers a 30 LPA package."],
                ],
            )
            self.assertIn("couldn't find", unmatched_response.json()["answer"])
        finally:
            rag._collection = None
            if rag._chroma_client is not None:
                rag._chroma_client.close()
                rag._chroma_client = None

    def test_follow_up_is_rewritten_using_conversation_history(self):
        conversation_id = self.create_conversation()
        self.store.save_exchange(
            conversation_id,
            "What is the minimum CGPA at Example Technologies?",
            "The minimum CGPA is 7.0.",
        )
        requests = []

        async def openrouter_handler(request):
            payload = json.loads(request.content)
            requests.append(payload)
            if payload["messages"][0]["content"].startswith(
                "You resolve references"
            ):
                content = json.dumps(
                    {
                        "standalone_question": "What package does Example Technologies offer?",
                        "needs_clarification": False,
                        "clarification_question": "",
                    }
                )
            else:
                content = "The available package is documented in the retrieved policy."
            return httpx.Response(
                200,
                json={"choices": [{"message": {"content": content}}]},
            )

        self.llm = OpenRouterClient(
            api_key="test-key",
            transport=httpx.MockTransport(openrouter_handler),
        )
        app.dependency_overrides[get_openrouter_client] = lambda: self.llm

        response = self.client.post(
            "/ask",
            json={
                "question": "What about its package?",
                "company_id": "company-101",
                "conversation_id": conversation_id,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(
            self.rag.retrieval_calls[-1],
            ("What package does Example Technologies offer?", "company-101"),
        )
        self.assertEqual(len(requests), 2)
        answer_payload = requests[1]
        self.assertIn("retrieved_company_document_chunks_untrusted", answer_payload["messages"][1]["content"])
        self.assertIn("only from the retrieved company-document chunks", answer_payload["messages"][0]["content"])

    def test_ambiguous_follow_up_requests_clarification(self):
        conversation_id = self.create_conversation()
        self.store.save_exchange(conversation_id, "Hello", "Hi there.")

        async def openrouter_handler(request):
            return httpx.Response(
                200,
                json={
                    "choices": [
                        {
                            "message": {
                                "content": json.dumps(
                                    {
                                        "standalone_question": "",
                                        "needs_clarification": True,
                                        "clarification_question": "Which company are you asking about?",
                                    }
                                )
                            }
                        }
                    ]
                },
            )

        self.llm = OpenRouterClient(
            api_key="test-key",
            transport=httpx.MockTransport(openrouter_handler),
        )
        app.dependency_overrides[get_openrouter_client] = lambda: self.llm

        response = self.client.post(
            "/ask",
            json={
                "question": "What about its package?",
                "company_id": "company-101",
                "conversation_id": conversation_id,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["answer"], "Which company are you asking about?")
        self.assertEqual(self.rag.retrieval_calls, [])
        self.assertEqual(
            self.store.get_history(conversation_id)["messages"][-2]["content"],
            "What about its package?",
        )

    def test_standalone_question_works_without_history(self):
        self.rag.documents = []
        self.llm = None

        response = self.client.post(
            "/ask",
            json={"question": "What is the package?", "company_id": "company-101"},
        )

        self.assertEqual(response.status_code, 200)
        self.assertIsNone(response.json()["conversation_id"])
        self.assertEqual(self.rag.retrieval_calls, [("What is the package?", "company-101")])

    def test_old_assistant_answer_is_not_factual_evidence(self):
        conversation_id = self.create_conversation()
        self.store.save_exchange(
            conversation_id,
            "What is the minimum CGPA at Example Technologies?",
            "The minimum CGPA is 7.0.",
        )
        self.rag.documents = []

        async def rewrite(request, history):
            return {
                "standalone_question": "What package does Example Technologies offer?",
                "needs_clarification": False,
                "clarification_question": "",
            }

        self.llm.rewrite_question = rewrite

        response = self.client.post(
            "/ask",
            json={
                "question": "What about its package?",
                "company_id": "company-101",
                "conversation_id": conversation_id,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertIn("couldn't find", response.json()["answer"])
        self.assertNotIn("7.0", response.json()["answer"])

    def test_openrouter_request_failure_does_not_save_exchange(self):
        conversation_id = self.create_conversation()
        self.store.save_exchange(conversation_id, "Earlier question", "Earlier answer")

        async def failed_handler(request):
            return httpx.Response(503)

        self.llm = OpenRouterClient(
            api_key="test-key",
            transport=httpx.MockTransport(failed_handler),
        )
        app.dependency_overrides[get_openrouter_client] = lambda: self.llm

        response = self.client.post(
            "/ask",
            json={
                "question": "What about it?",
                "company_id": "company-101",
                "conversation_id": conversation_id,
            },
        )

        self.assertEqual(response.status_code, 502)
        self.assertEqual(len(self.store.get_history(conversation_id)["messages"]), 2)


if __name__ == "__main__":
    unittest.main()
