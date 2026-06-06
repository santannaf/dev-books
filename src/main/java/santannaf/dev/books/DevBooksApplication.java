package santannaf.dev.books;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import santannaf.dev.books.config.ExtractionProperties;

@SpringBootApplication
@EnableConfigurationProperties(ExtractionProperties.class)
public class DevBooksApplication {
    static void main(String[] args) {
        SpringApplication.run(DevBooksApplication.class, args);
    }
}
