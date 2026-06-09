package santannaf.dev.books.entrypoint.controller.api;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.usecases.ChunkDocumentUseCase;
import santannaf.dev.books.usecases.ChunkingResult;
import santannaf.dev.books.usecases.GenerateEmbeddingsUseCase;

/** Aciona chunking + geração de embeddings de um livro já ingerido. */
@RestController
public class ChunkController {

    private final ChunkDocumentUseCase chunkDocumentUseCase;
    private final GenerateEmbeddingsUseCase generateEmbeddingsUseCase;

    public ChunkController(
            ChunkDocumentUseCase chunkDocumentUseCase,
            GenerateEmbeddingsUseCase generateEmbeddingsUseCase) {
        this.chunkDocumentUseCase = chunkDocumentUseCase;
        this.generateEmbeddingsUseCase = generateEmbeddingsUseCase;
    }

    @PostMapping("/books/{book}/chunk")
    public ChunkResponse chunk(@PathVariable String book) {
        ChunkingResult result = chunkDocumentUseCase.execute(book);
        int embedded = generateEmbeddingsUseCase.execute(result.documentId());
        return new ChunkResponse(book, result.chunkCount(), embedded);
    }

    public record ChunkResponse(String book, int chunkCount, int embedded) {
    }
}
