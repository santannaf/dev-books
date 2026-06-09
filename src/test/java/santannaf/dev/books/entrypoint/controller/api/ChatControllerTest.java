package santannaf.dev.books.entrypoint.controller.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.entities.Citation;
import santannaf.dev.books.exceptions.ChatCompletionException;
import santannaf.dev.books.usecases.AnswerQuestionUseCase;
import santannaf.dev.books.usecases.SaveChatTurnUseCase;

class ChatControllerTest {

    private final AnswerQuestionUseCase useCase = mock(AnswerQuestionUseCase.class);
    private final SaveChatTurnUseCase saveChatTurnUseCase = mock(SaveChatTurnUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(saveChatTurnUseCase.save(any(), any(), any(), any(), anyBoolean()))
                .thenReturn("11111111-1111-1111-1111-111111111111");
        mvc = MockMvcBuilders.standaloneSetup(new ChatController(useCase, saveChatTurnUseCase))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void answersWithCitations() throws Exception {
        when(useCase.answer(eq("o que é DDD?"), any())).thenReturn(new ChatAnswer(
                "DDD é... [1]", List.of(new Citation(1, "Livro", 42, 0.9)), false));

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"o que é DDD?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("DDD é... [1]"))
                .andExpect(jsonPath("$.insufficientContext").value(false))
                .andExpect(jsonPath("$.citations[0].book").value("Livro"))
                .andExpect(jsonPath("$.citations[0].page").value(42))
                // conversationId resultante vem do use case de persistência (novo quando ausente).
                .andExpect(jsonPath("$.conversationId").value("11111111-1111-1111-1111-111111111111"));
    }

    @Test
    void persistsTheTurnAfterAnswering() throws Exception {
        when(useCase.answer(any(), any())).thenReturn(new ChatAnswer(
                "DDD é... [1]", List.of(new Citation(1, "Livro", 42, 0.9)), false));

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"o que é DDD?\",\"conversationId\":\"abc\"}"))
                .andExpect(status().isOk());

        verify(saveChatTurnUseCase).save(eq("abc"), eq("o que é DDD?"), eq("DDD é... [1]"),
                eq(List.of(new Citation(1, "Livro", 42, 0.9))), eq(false));
    }

    @Test
    void blankQuestionReturns400AndDoesNotPersist() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());

        verify(saveChatTurnUseCase, never()).save(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void insufficientContextReturns200WithoutCitationsAndPersists() throws Exception {
        when(useCase.answer(any(), any())).thenReturn(new ChatAnswer("Não sei...", List.of(), true));

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"algo obscuro\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());

        // O turno "não sei" também é persistido (histórico reflete o que o usuário viu).
        verify(saveChatTurnUseCase).save(any(), eq("algo obscuro"), eq("Não sei..."), eq(List.of()), eq(true));
    }

    @Test
    void chatProviderFailureReturns502AndDoesNotPersist() throws Exception {
        when(useCase.answer(any(), any())).thenThrow(new ChatCompletionException("chat completion request failed"));

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"q\"}"))
                .andExpect(status().isBadGateway());

        verify(saveChatTurnUseCase, never()).save(any(), any(), any(), any(), anyBoolean());
    }
}
