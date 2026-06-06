package santannaf.dev.books.providers;

/** Snapshot of a job's status read from the Python service. */
public record RemoteStatus(String status, String extractorUsed, String markdownPath, String error) {
}
