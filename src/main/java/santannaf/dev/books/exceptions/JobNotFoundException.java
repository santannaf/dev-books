package santannaf.dev.books.exceptions;

/** Raised when a requested job id is unknown to the orchestrator. */
public final class JobNotFoundException extends BusinessException {

    public JobNotFoundException(String jobId) {
        super("Extraction job not found: " + jobId);
    }
}
