package santannaf.dev.books.dataproviders.client.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.providers.RemoteJob;
import santannaf.dev.books.providers.RemoteStatus;

class ExtractionServiceHttpDataProviderTest {

    @Test
    void triggerPostsAndParsesResponse() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://svc");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ExtractionServiceHttpDataProvider provider = new ExtractionServiceHttpDataProvider(builder.build());

        server.expect(requestTo("http://svc/extractions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"jobId\":\"j1\",\"book\":\"b\",\"status\":\"RUNNING\"}",
                        MediaType.APPLICATION_JSON));

        RemoteJob job = provider.trigger("input/books/b.pdf");

        assertThat(job.jobId()).isEqualTo("j1");
        assertThat(job.book()).isEqualTo("b");
        assertThat(job.status()).isEqualTo("RUNNING");
        server.verify();
    }

    @Test
    void getStatusParsesResponse() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://svc");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ExtractionServiceHttpDataProvider provider = new ExtractionServiceHttpDataProvider(builder.build());

        server.expect(requestTo("http://svc/extractions/j1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"status\":\"DONE\",\"extractorUsed\":\"marker\","
                                + "\"markdownPath\":\"/shared/b/document.md\",\"error\":null}",
                        MediaType.APPLICATION_JSON));

        RemoteStatus status = provider.getStatus("j1");

        assertThat(status.status()).isEqualTo("DONE");
        assertThat(status.extractorUsed()).isEqualTo("marker");
        assertThat(status.markdownPath()).isEqualTo("/shared/b/document.md");
        server.verify();
    }
}
