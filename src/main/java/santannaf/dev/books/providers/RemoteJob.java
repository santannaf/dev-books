package santannaf.dev.books.providers;

/** Result of triggering an extraction on the Python service. */
public record RemoteJob(String jobId, String book, String status) {
}
