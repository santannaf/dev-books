package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.config.ChunkingProperties;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.DocumentNotFoundException;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.SaveChunkProvider;

class ChunkDocumentUseCaseTest {

    private final FindDocumentProvider find = mock(FindDocumentProvider.class);
    private final SaveChunkProvider save = mock(SaveChunkProvider.class);
    private final ChunkDocumentUseCase useCase =
            new ChunkDocumentUseCase(find, save, new ChunkingProperties(512, 64));

    @Test
    void chunksAndReplaces() {
        Document doc = new Document(UUID.randomUUID(), "B", "src", ExtractorName.MARKER, "pt-BR", "/md",
                List.of(new DocumentChapter(0, ChapterKind.CHAPTER, 1, "Intro", 1, 5, "para um\n\npara dois")));
        when(find.findByBook("B")).thenReturn(Optional.of(doc));
        when(save.replaceForDocument(eq(doc.id()), anyList())).thenAnswer(inv -> inv.getArgument(1));

        ChunkingResult result = useCase.execute("B");

        assertThat(result.documentId()).isEqualTo(doc.id());
        assertThat(result.chunkCount()).isGreaterThan(0);
        verify(save).replaceForDocument(eq(doc.id()), anyList());
    }

    @Test
    void notIngestedThrows() {
        when(find.findByBook("ghost")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.execute("ghost")).isInstanceOf(DocumentNotFoundException.class);
    }
}
