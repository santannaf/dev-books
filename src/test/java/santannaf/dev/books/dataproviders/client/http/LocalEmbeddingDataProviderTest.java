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

class LocalEmbeddingDataProviderTest {

    private EmbeddingProperties props(int dimension) {
        return new EmbeddingProperties("local", "http://openai", "http://py", "BAAI/bge-m3", dimension, 64);
    }

    private LocalEmbeddingDataProvider provider(MockRestServiceServer[] holder, int dimension) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://py");
        holder[0] = MockRestServiceServer.bindTo(builder).build();
        return new LocalEmbeddingDataProvider(builder.build(), props(dimension));
    }

    @Test
    void mapsVectorsInRequestOrder() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        LocalEmbeddingDataProvider provider = provider(server, 3);
        server[0].expect(requestTo("http://py/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"vectors\":[[1,2,3],[4,5,6]],\"model\":\"bge-m3\",\"dimension\":3}",
                        MediaType.APPLICATION_JSON));

        List<float[]> vectors = provider.embed(List.of("a", "b"));

        assertThat(vectors.get(0)).containsExactly(1f, 2f, 3f);
        assertThat(vectors.get(1)).containsExactly(4f, 5f, 6f);
        server[0].verify();
    }

    @Test
    void rejectsWrongDimension() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        LocalEmbeddingDataProvider provider = provider(server, 3);
        server[0].expect(requestTo("http://py/embeddings"))
                .andRespond(withSuccess("{\"vectors\":[[1,2]]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.embed(List.of("a"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsSizeMismatch() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        LocalEmbeddingDataProvider provider = provider(server, 3);
        server[0].expect(requestTo("http://py/embeddings"))
                .andRespond(withSuccess("{\"vectors\":[[1,2,3]]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.embed(List.of("a", "b"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void emptyInputMakesNoHttpCall() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        LocalEmbeddingDataProvider provider = provider(server, 3); // server with no expectations

        assertThat(provider.embed(List.of())).isEmpty();
        server[0].verify(); // nenhuma requisição feita
    }
}
