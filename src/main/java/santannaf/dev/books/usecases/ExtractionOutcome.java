package santannaf.dev.books.usecases;

import santannaf.dev.books.entities.ExtractionJob;

/** Result of querying an extraction: the job plus the Markdown content when it is DONE. */
public record ExtractionOutcome(ExtractionJob job, String markdown) {
}
