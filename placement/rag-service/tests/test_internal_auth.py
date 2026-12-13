import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import pymupdf
from fastapi.testclient import TestClient

from conversation_store import ConversationStore
from main import app, get_conversation_store, get_openrouter_client, get_rag_service


TEST_INTERNAL_API_KEY = "test-internal-api-key"
WRONG_INTERNAL_API_KEY = "incorrect-internal-api-key"
KNOWN_CONVERSATION_ID = "0123456789abcdef0123456789abcdef"


class FakeRagService:
    def index_document(self, company_id, text):
        return 1

    def retrieve(self, question, company_id):
        return []

    def delete_document(self, source_document_id):
        return None


class InternalAuthenticationTests(unittest.TestCase):
    def setUp(self):
        self.environment = patch.dict(
            os.environ, {"RAG_INTERNAL_API_KEY": TEST_INTERNAL_API_KEY}
        )
        self.environment.start()
        self.temp_dir = tempfile.TemporaryDirectory()
        self.store = ConversationStore(Path(self.temp_dir.name) / "conversations.sqlite3")
        app.dependency_overrides[get_conversation_store] = lambda: self.store
        app.dependency_overrides[get_rag_service] = FakeRagService
        app.dependency_overrides[get_openrouter_client] = lambda: object()
        self.authorized_client = TestClient(
            app, headers={"X-Internal-API-Key": TEST_INTERNAL_API_KEY}
        )
        self.unauthenticated_client = TestClient(app)
        self.incorrect_key_client = TestClient(
            app, headers={"X-Internal-API-Key": WRONG_INTERNAL_API_KEY}
        )

    def tearDown(self):
        app.dependency_overrides.clear()
        self.authorized_client.close()
        self.unauthenticated_client.close()
        self.incorrect_key_client.close()
        self.temp_dir.cleanup()
        self.environment.stop()

    @staticmethod
    def pdf_bytes():
        document = pymupdf.open()
        document.new_page().insert_text((72, 72), "Internal authentication test document")
        content = document.tobytes()
        document.close()
        return content

    def protected_requests(self, client):
        conversation_id = self.store.create_conversation()["conversation_id"]
        pdf = self.pdf_bytes()
        return [
            client.post(
                "/documents/extract",
                files={"file": ("policy.pdf", pdf, "application/pdf")},
            ),
            client.post(
                "/documents/index",
                data={"company_id": "company-101"},
                files={"file": ("policy.pdf", pdf, "application/pdf")},
            ),
            client.delete("/documents/42/index"),
            client.post(
                "/ask",
                json={"question": "What is the policy?", "company_id": "company-101"},
            ),
            client.post("/conversations"),
            client.get(f"/conversations/{conversation_id}/history"),
            client.delete(f"/conversations/{conversation_id}"),
        ]

    def test_all_rag_endpoints_reject_missing_internal_key(self):
        for response in self.protected_requests(self.unauthenticated_client):
            with self.subTest(path=response.request.url.path):
                self.assertEqual(response.status_code, 401)
                self.assertEqual(response.json(), {"detail": "Unauthorized"})

    def test_all_rag_endpoints_reject_incorrect_internal_key(self):
        for response in self.protected_requests(self.incorrect_key_client):
            with self.subTest(path=response.request.url.path):
                self.assertEqual(response.status_code, 401)
                self.assertEqual(response.json(), {"detail": "Unauthorized"})

    def test_correct_internal_key_can_access_all_rag_endpoints(self):
        responses = self.protected_requests(self.authorized_client)

        self.assertEqual(
            [response.status_code for response in responses],
            [200, 201, 204, 200, 201, 200, 204],
        )

    def test_health_is_public_without_internal_key(self):
        response = self.unauthenticated_client.get("/health")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "ok"})
        self.assertNotIn("key", response.text.lower())

    def test_missing_server_secret_fails_closed(self):
        with patch.dict(os.environ, {"RAG_INTERNAL_API_KEY": ""}):
            response = self.unauthenticated_client.get(
                f"/conversations/{KNOWN_CONVERSATION_ID}/history",
                headers={"X-Internal-API-Key": TEST_INTERNAL_API_KEY},
            )

        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.json(), {"detail": "Unauthorized"})


if __name__ == "__main__":
    unittest.main()
