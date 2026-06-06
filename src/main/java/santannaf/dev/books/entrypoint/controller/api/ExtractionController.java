package santannaf.dev.books.entrypoint.controller.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import santannaf.dev.books.entities.ExtractionJob;
import santannaf.dev.books.usecases.ExtractionOutcome;
import santannaf.dev.books.usecases.GetExtractionResultUseCase;
import santannaf.dev.books.usecases.RequestBookExtractionUseCase;

/** HTTP entry point for triggering and querying book extractions. */
@RestController
@RequestMapping("/books/extract")
public class ExtractionController {

    private final RequestBookExtractionUseCase requestBookExtractionUseCase;
    private final GetExtractionResultUseCase getExtractionResultUseCase;

    public ExtractionController(
            RequestBookExtractionUseCase requestBookExtractionUseCase,
            GetExtractionResultUseCase getExtractionResultUseCase) {
        this.requestBookExtractionUseCase = requestBookExtractionUseCase;
        this.getExtractionResultUseCase = getExtractionResultUseCase;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobResponse extract(@RequestBody ExtractBookRequest request) {
        ExtractionJob job = requestBookExtractionUseCase.execute(request.pdfPath());
        return new JobResponse(job.id(), job.book(), job.status().name());
    }

    @GetMapping("/{jobId}")
    public ResultResponse result(@PathVariable String jobId) {
        ExtractionOutcome outcome = getExtractionResultUseCase.execute(jobId);
        ExtractionJob job = outcome.job();
        return new ResultResponse(
                job.id(),
                job.book(),
                job.status().name(),
                job.extractorUsed() == null ? null : job.extractorUsed().name(),
                job.markdownPath(),
                job.error(),
                outcome.markdown());
    }

    public record ExtractBookRequest(String pdfPath) {
    }

    public record JobResponse(String jobId, String book, String status) {
    }

    public record ResultResponse(
            String jobId,
            String book,
            String status,
            String extractorUsed,
            String markdownPath,
            String error,
            String markdown) {
    }
}
