package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.ExtractionNotReadyException;
import santannaf.dev.books.usecases.IngestDocumentUseCase;

class BookIngestionControllerTest {

    private final IngestDocumentUseCase useCase = mock(IngestDocumentUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new BookIngestionController(useCase))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void ingestReturns200WithChapterCount() throws Exception {
        Document doc = new Document(UUID.randomUUID(), "Effective_Java", "input/books/Effective_Java.pdf",
                ExtractorName.MARKER, "pt-BR", "/shared/Effective_Java/document.md",
                List.of(
                        new DocumentChapter(0, ChapterKind.CHAPTER, 1, "Um", 1, 2, "c1"),
                        new DocumentChapter(1, ChapterKind.CHAPTER, 2, "Dois", 3, 4, "c2")));
        when(useCase.execute("Effective_Java")).thenReturn(doc);

        mvc.perform(post("/books/Effective_Java/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.book").value("Effective_Java"))
                .andExpect(jsonPath("$.extractorUsed").value("MARKER"))
                .andExpect(jsonPath("$.chapterCount").value(2));
    }

    @Test
    void notReadyReturns409() throws Exception {
        when(useCase.execute("B")).thenThrow(new ExtractionNotReadyException("running"));

        mvc.perform(post("/books/B/ingest")).andExpect(status().isConflict());
    }
}
