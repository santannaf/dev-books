"""Domain errors for the extraction service (Proposal 01)."""


class ExtractionError(Exception):
    """Base error for extraction failures."""


class AllExtractorsFailed(ExtractionError):
    """Raised when every extractor in the fallback chain failed."""


class InvalidPdfPath(ExtractionError):
    """Raised when the requested PDF path is missing or outside the allowed input dir."""
