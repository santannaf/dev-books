package santannaf.dev.books.entities;

/** Lifecycle state of an extraction job, mirroring the Python service's status.json. */
public enum ExtractionStatus {
    RUNNING,
    DONE,
    FAILED;

    public static ExtractionStatus fromWire(String value) {
        return ExtractionStatus.valueOf(value.trim().toUpperCase());
    }
}
