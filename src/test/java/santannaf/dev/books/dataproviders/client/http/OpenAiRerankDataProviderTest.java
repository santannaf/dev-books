package santannaf.dev.books.dataproviders.client.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.SearchProperties;
import santannaf.dev.books.entities.SearchCandidate;

class OpenAiRerankDataProviderTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    private List<SearchCandidate> candidates() {
        return List.of(
                new SearchCandidate(a, "bk", 1, "alpha", 0.3),
                new SearchCandidate(b, "bk", 2, "beta", 0.2),
                new SearchCandidate(c, "bk", 3, "gamma", 0.1));
    }

    private OpenAiRerankDataProvider provider(MockRestServiceServer[] holder, String responseContent) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://openai");
        holder[0] = MockRestServiceServer.bindTo(builder).build();
        SearchProperties props = new SearchProperties(50, 50, 60, 20, true, "gpt-4o-mini", 10, 50, false, 3, 0.6);
        OpenAiRerankDataProvider provider = new OpenAiRerankDataProvider(builder.build(), props);
        holder[0].expect(requestTo("http://openai/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"" + responseContent + "\"}}]}",
                        MediaType.APPLICATION_JSON));
        return provider;
    }

    @Test
    void reordersByReturnedOrder() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        OpenAiRerankDataProvider provider = provider(server, "[2,0,1]");

        List<SearchCandidate> reranked = provider.rerank("q", candidates());

        assertThat(reranked.stream().map(SearchCandidate::chunkId).toList()).containsExactly(c, a, b);
        server[0].verify();
    }

    @Test
    void invalidResponseKeepsInputOrder() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        OpenAiRerankDataProvider provider = provider(server, "desculpe, não sei");

        List<SearchCandidate> reranked = provider.rerank("q", candidates());

        assertThat(reranked.stream().map(SearchCandidate::chunkId).toList()).containsExactly(a, b, c);
    }
}
