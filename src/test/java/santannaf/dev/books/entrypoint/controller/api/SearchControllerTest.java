package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;
import santannaf.dev.books.entities.SearchFilters;
import santannaf.dev.books.usecases.MultiIntentRetrievalUseCase;

class SearchControllerTest {

    private final MultiIntentRetrievalUseCase useCase = mock(MultiIntentRetrievalUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        SearchProperties props = new SearchProperties(50, 50, 60, 20, true, "gpt-4o-mini", 10, 25, false, 3, 0.6);
        mvc = MockMvcBuilders.standaloneSetup(new SearchController(useCase, props))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void returns200WithRankedChunks() throws Exception {
        when(useCase.search(eq("arquitetura"), anyInt(), any())).thenReturn(
                List.of(new SearchCandidate(UUID.randomUUID(), "Livro", 42, "trecho", 0.9)));

        mvc.perform(post("/search").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"arquitetura\",\"topK\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].book").value("Livro"))
                .andExpect(jsonPath("$[0].page").value(42))
                .andExpect(jsonPath("$[0].text").value("trecho"));
    }

    @Test
    void blankQueryReturns400() throws Exception {
        mvc.perform(post("/search").contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cappsTopKAndForwardsFilter() throws Exception {
        when(useCase.search(eq("q"), anyInt(), any())).thenReturn(List.of());

        mvc.perform(post("/search").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"topK\":999,\"filters\":{\"book\":\"Livro\"}}"))
                .andExpect(status().isOk());

        ArgumentCaptor<Integer> topK = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<SearchFilters> filters = ArgumentCaptor.forClass(SearchFilters.class);
        verify(useCase).search(eq("q"), topK.capture(), filters.capture());
        org.assertj.core.api.Assertions.assertThat(topK.getValue()).isEqualTo(25); // teto topKMax
        org.assertj.core.api.Assertions.assertThat(filters.getValue().book()).isEqualTo("Livro");
    }
}
