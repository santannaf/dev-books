package santannaf.dev.books.entrypoint.controller.api;

import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.entities.ChatAnswer;
import santannaf.dev.books.usecases.AnswerQuestionUseCase;
import santannaf.dev.books.usecases.SaveChatTurnUseCase;

/** Chat RAG: pergunta → resposta fundamentada nos livros, com citações rastreáveis. */
@RestController
public class ChatController {

    private final AnswerQuestionUseCase answerQuestionUseCase;
    private final SaveChatTurnUseCase saveChatTurnUseCase;

    public ChatController(AnswerQuestionUseCase answerQuestionUseCase, SaveChatTurnUseCase saveChatTurnUseCase) {
        this.answerQuestionUseCase = answerQuestionUseCase;
        this.saveChatTurnUseCase = saveChatTurnUseCase;
    }

    @PostMapping("/chat")
    public ChatResponse chat(@RequestBody ChatRequest request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new IllegalArgumentException("question is required");
        }
        ChatAnswer answer = answerQuestionUseCase.answer(request.question(), request.conversationId());
        List<CitationDto> citations = answer.citations().stream()
                .map(c -> new CitationDto(c.marker(), c.book(), c.page(), c.score()))
                .toList();
        // Persiste o turno (inclusive o "não sei") e devolve o id resultante — novo quando ausente.
        String conversationId = saveChatTurnUseCase.save(request.conversationId(), request.question(),
                answer.answer(), answer.citations(), answer.insufficientContext());
        return new ChatResponse(answer.answer(), conversationId, answer.insufficientContext(), citations);
    }

    public record ChatRequest(String question, String conversationId) {
    }

    public record ChatResponse(String answer, String conversationId, boolean insufficientContext,
                               List<CitationDto> citations) {
    }

    public record CitationDto(int marker, String book, Integer page, double score) {
    }
}
