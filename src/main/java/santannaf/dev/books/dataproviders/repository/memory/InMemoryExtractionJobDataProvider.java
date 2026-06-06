package santannaf.dev.books.dataproviders.repository.memory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.providers.FindExtractionJobProvider;
import santannaf.dev.books.providers.SaveExtractionJobProvider;

/**
 * In-memory job store for this phase. Swappable for a Postgres-backed provider later without
 * touching the use cases.
 */
@Component
public class InMemoryExtractionJobDataProvider implements SaveExtractionJobProvider, FindExtractionJobProvider {

    private final Map<String, ExtractionJob> jobs = new ConcurrentHashMap<>();

    @Override
    public void save(ExtractionJob job) {
        jobs.put(job.id(), job);
    }

    @Override
    public Optional<ExtractionJob> find(String jobId) {
        return Optional.ofNullable(jobs.get(jobId));
    }
}
