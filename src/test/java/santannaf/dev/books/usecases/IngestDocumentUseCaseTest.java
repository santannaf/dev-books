package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.ExtractionNotReadyException;
import santannaf.dev.books.providers.FindDocumentProvider;
import santannaf.dev.books.providers.MarkdownContent;
import santannaf.dev.books.providers.ReadBookMarkdownProvider;
import santannaf.dev.books.providers.SaveDocumentProvider;

class IngestDocumentUseCaseTest {

    private final ReadBookMarkdownProvider read = mock(ReadBookMarkdownProvider.class);
    private final SaveDocumentProvider save = mock(SaveDocumentProvider.class);
    private final FindDocumentProvider find = mock(FindDocumentProvider.class);
    private final IngestDocumentUseCase useCase = new IngestDocumentUseCase(read, save, find);

    private static final String MD = """
            # B

            <!-- extractor: marker -->
            <!-- source: input/books/B.pdf -->
            <!-- language: pt-BR -->

            ---

            ## Capítulo 1: Um <!-- pages: 1-5 -->

            corpo 1

            ## Capítulo 2: Dois <!-- pages: 6-9 -->

            corpo 2
            """;

    @Test
    void parsesAndPersists() {
        when(read.read("B")).thenReturn(new MarkdownContent("/shared/B/document.md", MD));
        when(find.findByBook("B")).thenReturn(Optional.empty());
        when(save.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Document result = useCase.execute("B");

        assertThat(result.book()).isEqualTo("B");
        assertThat(result.extractorUsed()).isEqualTo(ExtractorName.MARKER);
        assertThat(result.chapterCount()).isEqualTo(2);
        verify(save).save(any(Document.class));
    }

    @Test
    void notReadyDoesNotPersist() {
        when(read.read("B")).thenThrow(new ExtractionNotReadyException("running"));

        assertThatThrownBy(() -> useCase.execute("B")).isInstanceOf(ExtractionNotReadyException.class);
        verify(save, never()).save(any());
    }

    @Test
    void reingestionReusesExistingIdForReplacement() {
        UUID existingId = UUID.randomUUID();
        when(read.read("B")).thenReturn(new MarkdownContent("/shared/B/document.md", MD));
        when(find.findByBook("B")).thenReturn(Optional.of(
                new Document(existingId, "B", "x", ExtractorName.MARKER, "pt-BR", "/old", java.util.List.of())));
        when(save.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        useCase.execute("B");

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(save).save(captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(existingId);
    }
}
