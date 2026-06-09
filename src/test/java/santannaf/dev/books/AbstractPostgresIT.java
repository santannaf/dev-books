package santannaf.dev.books;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de testes de integração com Postgres + pgvector real via Testcontainers (singleton).
 *
 * H2 não suporta pgvector, então qualquer teste que toque o tipo {@code vector}, a extensão ou as
 * migrations roda contra {@code pgvector/pgvector:pg16}. O container é {@code static} e iniciado uma
 * única vez por execução (Ryuk encerra no fim da JVM), evitando subir um container por classe.
 */
public abstract class AbstractPostgresIT {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("devbooks")
            .withUsername("devbooks")
            .withPassword("devbooks");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
}
