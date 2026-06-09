package santannaf.dev.books.dataproviders.client.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.EmbeddingProperties;

class OpenAiEmbeddingDataProviderTest {

    private OpenAiEmbeddingDataProvider provider(MockRestServiceServer[] holder, int dimension) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://openai");
        holder[0] = MockRestServiceServer.bindTo(builder).build();
        EmbeddingProperties props = new EmbeddingProperties(
                "openai", "http://openai", "http://localhost:8000", "text-embedding-3-small", dimension, 64);
        return new OpenAiEmbeddingDataProvider(builder.build(), props);
    }

    @Test
    void returnsVectorsOrderedByIndex() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        OpenAiEmbeddingDataProvider provider = provider(server, 3);
        server[0].expect(requestTo("http://openai/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"data\":[{\"index\":1,\"embedding\":[0.1,0.2,0.3]},{\"index\":0,\"embedding\":[1,2,3]}]}",
                        MediaType.APPLICATION_JSON));

        List<float[]> vectors = provider.embed(List.of("a", "b"));

        assertThat(vectors.get(0)).containsExactly(1f, 2f, 3f);
        assertThat(vectors.get(1)[0]).isEqualTo(0.1f);
        server[0].verify();
    }

    @Test
    void rejectsWrongDimension() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        OpenAiEmbeddingDataProvider provider = provider(server, 3);
        server[0].expect(requestTo("http://openai/embeddings"))
                .andRespond(withSuccess("{\"data\":[{\"index\":0,\"embedding\":[1,2]}]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.embed(List.of("a"))).isInstanceOf(IllegalStateException.class);
    }
}
