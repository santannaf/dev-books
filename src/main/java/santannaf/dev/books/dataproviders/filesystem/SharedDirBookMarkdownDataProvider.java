package santannaf.dev.books.dataproviders.filesystem;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;
import santannaf.dev.books.config.IngestionProperties;
import santannaf.dev.books.exceptions.ExtractionNotReadyException;
import santannaf.dev.books.exceptions.MarkdownNotFoundException;
import santannaf.dev.books.providers.MarkdownContent;
import santannaf.dev.books.providers.ReadBookMarkdownProvider;

/** Lê o document.md de um livro do diretório compartilhado, validando status.json = DONE. */
@Component
public class SharedDirBookMarkdownDataProvider implements ReadBookMarkdownProvider {

    private final Path sharedDir;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SharedDirBookMarkdownDataProvider(IngestionProperties properties) {
        this.sharedDir = Path.of(properties.sharedDir());
    }

    @Override
    public MarkdownContent read(String book) {
        Path dir = sharedDir.resolve(book);
        Path statusFile = dir.resolve("status.json");
        if (!Files.isRegularFile(statusFile)) {
            throw new ExtractionNotReadyException("no extraction found for book: " + book);
        }

        String status = readStatus(book, statusFile);
        if (!"DONE".equals(status)) {
            throw new ExtractionNotReadyException(
                    "extraction not DONE for book " + book + " (status=" + status + ")");
        }

        Path markdown = dir.resolve("document.md");
        if (!Files.isRegularFile(markdown)) {
            throw new MarkdownNotFoundException("status is DONE but document.md not found for book: " + book);
        }
        try {
            return new MarkdownContent(markdown.toString(), Files.readString(markdown));
        } catch (IOException error) {
            throw new MarkdownNotFoundException("failed to read document.md for book: " + book, error);
        }
    }

    private String readStatus(String book, Path statusFile) {
        try {
            JsonNode node = objectMapper.readTree(Files.readString(statusFile));
            return node.path("status").asText(null);
        } catch (IOException error) {
            throw new ExtractionNotReadyException("failed to read status.json for book: " + book);
        }
    }
}
