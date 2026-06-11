package santannaf.dev.books.dataproviders.repository.postgres;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.CrudRepository;

/** Repositório Spring Data JDBC interno da camada de infraestrutura (não exposto aos use cases). */
public interface ExtractionJobRepository extends CrudRepository<ExtractionJobRecord, UUID> {

    Optional<ExtractionJobRecord> findByJobId(String jobId);
}
