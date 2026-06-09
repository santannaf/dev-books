package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.exceptions.DocumentNotFoundException;
import santannaf.dev.books.usecases.ChunkDocumentUseCase;
import santannaf.dev.books.usecases.ChunkingResult;
import santannaf.dev.books.usecases.GenerateEmbeddingsUseCase;

class ChunkControllerTest {

    private final ChunkDocumentUseCase chunkUseCase = mock(ChunkDocumentUseCase.class);
    private final GenerateEmbeddingsUseCase embeddingsUseCase = mock(GenerateEmbeddingsUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ChunkController(chunkUseCase, embeddingsUseCase))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void chunkReturns200WithCounts() throws Exception {
        UUID docId = UUID.randomUUID();
        when(chunkUseCase.execute("B")).thenReturn(new ChunkingResult(docId, 5));
        when(embeddingsUseCase.execute(docId)).thenReturn(5);

        mvc.perform(post("/books/B/chunk"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.book").value("B"))
                .andExpect(jsonPath("$.chunkCount").value(5))
                .andExpect(jsonPath("$.embedded").value(5));
    }

    @Test
    void notIngestedReturns404() throws Exception {
        when(chunkUseCase.execute("B")).thenThrow(new DocumentNotFoundException("not ingested"));
        mvc.perform(post("/books/B/chunk")).andExpect(status().isNotFound());
    }
}
