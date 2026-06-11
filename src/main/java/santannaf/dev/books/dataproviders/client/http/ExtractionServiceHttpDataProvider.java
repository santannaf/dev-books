package santannaf.dev.books.dataproviders.client.http;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.providers.GetExtractionStatusProvider;
import santannaf.dev.books.providers.RemoteJob;
import santannaf.dev.books.providers.RemoteStatus;
import santannaf.dev.books.providers.TriggerExtractionProvider;

/** Calls the Python FastAPI extraction service over HTTP. */
@Service
public class ExtractionServiceHttpDataProvider implements TriggerExtractionProvider, GetExtractionStatusProvider {

    private final RestClient restClient;

    public ExtractionServiceHttpDataProvider(RestClient extractionRestClient) {
        this.restClient = extractionRestClient;
    }

    @Override
    public RemoteJob trigger(String pdfPath) {
        TriggerResponse response = restClient.post()
                .uri("/extractions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new TriggerRequest(pdfPath))
                .retrieve()
                .body(TriggerResponse.class);
        assert response != null;
        return new RemoteJob(response.jobId(), response.book(), response.status());
    }

    @Override
    public RemoteStatus getStatus(String jobId) {
        StatusResponse response = restClient.get()
                .uri("/extractions/{jobId}", jobId)
                .retrieve()
                .body(StatusResponse.class);
        assert response != null;
        return new RemoteStatus(response.status(), response.extractorUsed(), response.markdownPath(), response.error());
    }

    record TriggerRequest(String pdfPath) {
    }

    record TriggerResponse(String jobId, String book, String status) {
    }

    record StatusResponse(String status, String extractorUsed, String markdownPath, String error) {
    }
}
