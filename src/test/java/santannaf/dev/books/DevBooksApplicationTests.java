package santannaf.dev.books;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Carrega o contexto completo contra um Postgres real (Testcontainers) — datasource + Flyway na subida. */
@SpringBootTest
class DevBooksApplicationTests extends AbstractPostgresIT {

    @Test
    void contextLoads() {
    }

}
