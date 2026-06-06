package santannaf.dev.books.providers;

/** Port: reads the generated document.md from the shared directory. */
public interface ReadMarkdownProvider {

    String read(String markdownPath);
}
