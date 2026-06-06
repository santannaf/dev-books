package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.usecases.ExtractionOutcome;
import santannaf.dev.books.usecases.GetExtractionResultUseCase;
import santannaf.dev.books.usecases.RequestBookExtractionUseCase;

class ExtractionControllerTest {

    private final RequestBookExtractionUseCase requestUseCase = mock(RequestBookExtractionUseCase.class);
    private final GetExtractionResultUseCase resultUseCase = mock(GetExtractionResultUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ExtractionController(requestUseCase, resultUseCase))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void postReturns202WithJobId() throws Exception {
        when(requestUseCase.execute("input/books/b.pdf"))
                .thenReturn(ExtractionJob.running("j1", "b", "input/books/b.pdf"));

        mvc.perform(post("/books/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pdfPath\":\"input/books/b.pdf\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value("j1"))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    void getReturnsStatus() throws Exception {
        ExtractionJob done = ExtractionJob.running("j1", "b", "b.pdf")
                .completed(ExtractorName.MARKER, "/shared/b/document.md");
        when(resultUseCase.execute("j1")).thenReturn(new ExtractionOutcome(done, "# Book\n"));

        mvc.perform(get("/books/extract/j1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.extractorUsed").value("MARKER"));
    }

    @Test
    void postBlankPathReturns400() throws Exception {
        when(requestUseCase.execute(any())).thenThrow(new IllegalArgumentException("pdfPath is required"));

        mvc.perform(post("/books/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
