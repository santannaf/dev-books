package santannaf.dev.books.config;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Habilitação explícita do Flyway (foundation-postgres-pgvector).
 *
 * O Spring Boot 4 não autoconfigura o Flyway apenas pela presença do jar no classpath. Rodamos a
 * migração num {@link ApplicationRunner} (no startup do runtime, não durante o processamento AOT
 * — que constrói o contexto em build-time, sem banco). Spring Data JDBC não consulta o banco na
 * subida, então migrar via runner antes do app atender requisições é suficiente e seguro.
 */
@Configuration
public class DatabaseConfig {

    @Bean
    public ApplicationRunner flywayMigration(
            DataSource dataSource,
            @Value("${spring.flyway.locations:classpath:db/migration}") String locations) {
        return args -> Flyway.configure()
                .dataSource(dataSource)
                .locations(locations.split(","))
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }
}
