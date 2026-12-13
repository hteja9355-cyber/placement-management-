import os
import unittest
from unittest.mock import patch

import pymupdf
from fastapi.testclient import TestClient

from main import MAX_PDF_SIZE_BYTES, app
from pdf_processor import extract_pdf_text


TEST_INTERNAL_API_KEY = "test-internal-api-key"


def create_pdf() -> bytes:
    document = pymupdf.open()
    page = document.new_page()
    page.insert_text((72, 72), "Campus placement policy")
    pdf_bytes = document.tobytes()
    document.close()
    return pdf_bytes


class PdfExtractionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.environment = patch.dict(
            os.environ, {"RAG_INTERNAL_API_KEY": TEST_INTERNAL_API_KEY}
        )
        self.environment.start()
        self.client = TestClient(
            app, headers={"X-Internal-API-Key": TEST_INTERNAL_API_KEY}
        )

    def tearDown(self) -> None:
        self.client.close()
        self.environment.stop()

    def test_health_endpoint_still_works(self) -> None:
        response = self.client.get("/health")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "ok"})

    def test_extracts_text_from_uploaded_pdf(self) -> None:
        response = self.client.post(
            "/documents/extract",
            files={"file": ("policy.pdf", create_pdf(), "application/pdf")},
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["page_count"], 1)
        self.assertIn("Campus placement policy", response.json()["extracted_text"])

    def test_rejects_invalid_pdf(self) -> None:
        response = self.client.post(
            "/documents/extract",
            files={"file": ("invalid.pdf", b"not a PDF", "application/pdf")},
        )

        self.assertEqual(response.status_code, 400)

    def test_rejects_empty_upload(self) -> None:
        response = self.client.post(
            "/documents/extract",
            files={"file": ("empty.pdf", b"", "application/pdf")},
        )

        self.assertEqual(response.status_code, 400)

    def test_rejects_upload_over_10_mb(self) -> None:
        response = self.client.post(
            "/documents/extract",
            files={"file": ("large.pdf", b"x" * (MAX_PDF_SIZE_BYTES + 1), "application/pdf")},
        )

        self.assertEqual(response.status_code, 413)

    def test_processor_rejects_invalid_pdf_bytes(self) -> None:
        with self.assertRaises(ValueError):
            extract_pdf_text(b"not a PDF")


if __name__ == "__main__":
    unittest.main()
