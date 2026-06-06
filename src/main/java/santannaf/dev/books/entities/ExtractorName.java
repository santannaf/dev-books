package santannaf.dev.books.entities;

/** Which extractor produced the result. Marker is primary, PyMuPDF is the fallback. */
public enum ExtractorName {
    MARKER,
    PYMUPDF;

    public static ExtractorName fromWire(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return ExtractorName.valueOf(value.trim().toUpperCase());
    }
}
