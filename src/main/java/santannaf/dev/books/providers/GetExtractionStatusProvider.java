package santannaf.dev.books.providers;

/** Port: reads the current status of an extraction job from the Python service. */
public interface GetExtractionStatusProvider {

    RemoteStatus getStatus(String jobId);
}
