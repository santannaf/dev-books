package santannaf.dev.books.dataproviders.client.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.AnthropicProperties;
import santannaf.dev.books.exceptions.ChatCompletionException;

class AnthropicChatCompletionDataProviderTest {

    private AnthropicProperties props() {
        return new AnthropicProperties("http://anthropic", "claude-opus-4-8", 1024, "2023-06-01", 5000, 60000, 8);
    }

    @Test
    void postsMessagesWithHeadersAndParsesText() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://anthropic");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AnthropicChatCompletionDataProvider provider =
                new AnthropicChatCompletionDataProvider(builder.build(), props());

        server.expect(requestTo("http://anthropic/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("anthropic-version", "2023-06-01"))
                .andExpect(header("x-api-key", Matchers.notNullValue()))
                .andRespond(withSuccess(
                        "{\"content\":[{\"type\":\"text\",\"text\":\"Olá \"},{\"type\":\"text\",\"text\":\"mundo\"}]}",
                        MediaType.APPLICATION_JSON));

        String text = provider.complete("system", "pergunta");

        assertThat(text).isEqualTo("Olá mundo");
        server.verify();
    }

    @Test
    void errorStatusBecomesChatCompletionException() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://anthropic");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AnthropicChatCompletionDataProvider provider =
                new AnthropicChatCompletionDataProvider(builder.build(), props());

        server.expect(requestTo("http://anthropic/v1/messages")).andRespond(withServerError());

        assertThatThrownBy(() -> provider.complete("s", "p"))
                .isInstanceOf(ChatCompletionException.class);
    }
}
