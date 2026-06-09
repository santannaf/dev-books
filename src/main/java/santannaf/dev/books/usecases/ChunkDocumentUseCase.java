package santannaf.dev.books.usecases;

import jakarta.inject.Named;
import java.util.List;
import santannaf.dev.books.config.ChunkingProperties;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.exceptions.DocumentNotFoundException;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.SaveChunkProvider;

/**
 * Chunka um livro já ingerido: carrega o {@link Document} (com capítulos) por book, aplica o chunker
 * de domínio e substitui os chunks daquele documento. Depende apenas de portas.
 */
@Named
public class ChunkDocumentUseCase {

    private final FindDocumentProvider findDocumentProvider;
    private final SaveChunkProvider saveChunkProvider;
    private final ChunkingProperties chunkingProperties;
    private final MarkdownChunker chunker = new MarkdownChunker(new TokenCounter());

    public ChunkDocumentUseCase(
            FindDocumentProvider findDocumentProvider,
            SaveChunkProvider saveChunkProvider,
            ChunkingProperties chunkingProperties) {
        this.findDocumentProvider = findDocumentProvider;
        this.saveChunkProvider = saveChunkProvider;
        this.chunkingProperties = chunkingProperties;
    }

    public ChunkingResult execute(String book) {
        Document document = findDocumentProvider.findByBook(book)
                .orElseThrow(() -> new DocumentNotFoundException("document not ingested for book: " + book));

        List<Chunk> chunks = chunker.chunk(document.id(), document.chapters(), chunkingProperties.toOptions());
        List<Chunk> saved = saveChunkProvider.replaceForDocument(document.id(), chunks);
        return new ChunkingResult(document.id(), saved.size());
    }
}
