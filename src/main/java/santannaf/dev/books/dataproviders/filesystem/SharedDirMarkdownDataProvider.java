package santannaf.dev.books.dataproviders.filesystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;
import santannaf.dev.books.exceptions.MarkdownNotFoundException;
import santannaf.dev.books.providers.ReadMarkdownProvider;

/** Reads document.md from the shared file-drop directory. */
@Component
public class SharedDirMarkdownDataProvider implements ReadMarkdownProvider {

    @Override
    public String read(String markdownPath) {
        Path path = Path.of(markdownPath);
        if (!Files.isRegularFile(path)) {
            throw new MarkdownNotFoundException("Markdown not found: " + markdownPath);
        }
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new MarkdownNotFoundException("Failed to read markdown: " + markdownPath, e);
        }
    }
}
