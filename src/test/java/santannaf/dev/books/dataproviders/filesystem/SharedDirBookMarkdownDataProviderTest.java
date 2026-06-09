package santannaf.dev.books.dataproviders.filesystem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.config.IngestionProperties;
import santannaf.dev.books.exceptions.ExtractionNotReadyException;
import santannaf.dev.books.exceptions.MarkdownNotFoundException;
import santannaf.dev.books.providers.MarkdownContent;

class SharedDirBookMarkdownDataProviderTest {

    @TempDir
    Path shared;

    private SharedDirBookMarkdownDataProvider provider() {
        return new SharedDirBookMarkdownDataProvider(new IngestionProperties(shared.toString(), false));
    }

    private void writeBook(String book, String status, String markdown) throws IOException {
        Path dir = Files.createDirectories(shared.resolve(book));
        Files.writeString(dir.resolve("status.json"), "{\"status\":\"" + status + "\"}");
        if (markdown != null) {
            Files.writeString(dir.resolve("document.md"), markdown);
        }
    }

    @Test
    void readsWhenDone() throws IOException {
        writeBook("B", "DONE", "# B\n\nconteúdo\n");

        MarkdownContent content = provider().read("B");

        assertThat(content.text()).contains("conteúdo");
        assertThat(content.markdownPath()).endsWith("document.md");
    }

    @Test
    void notReadyWhenRunning() throws IOException {
        writeBook("B", "RUNNING", "# B\n");
        assertThatThrownBy(() -> provider().read("B")).isInstanceOf(ExtractionNotReadyException.class);
    }

    @Test
    void notReadyWhenBookMissing() {
        assertThatThrownBy(() -> provider().read("ghost")).isInstanceOf(ExtractionNotReadyException.class);
    }

    @Test
    void markdownMissingDespiteDone() throws IOException {
        writeBook("B", "DONE", null);
        assertThatThrownBy(() -> provider().read("B")).isInstanceOf(MarkdownNotFoundException.class);
    }
}
