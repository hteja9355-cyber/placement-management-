import pymupdf
def extract_pdf_text(pdf_bytes: bytes) -> tuple[str, int]:
    """Extract text from each page of a PDF supplied as bytes."""
    if not pdf_bytes:
        raise ValueError("The PDF is empty.")

    try:
        with pymupdf.open(stream=pdf_bytes, filetype="pdf") as document:
            page_count = document.page_count
            extracted_text = "\n".join(page.get_text() for page in document)
    except (pymupdf.FileDataError, pymupdf.EmptyFileError, RuntimeError, ValueError) as exc:
        raise ValueError("The uploaded file is not a readable PDF.") from exc

    return extracted_text, page_count
