package santannaf.dev.books.dataproviders.client.http;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;
import santannaf.dev.books.config.EmbeddingProperties;
import santannaf.dev.books.providers.EmbeddingProvider;

/** Verifica que exatamente um EmbeddingProvider é ativado por config (default local; openai opt-in). */
class EmbeddingProviderSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean("openAiRestClient", RestClient.class, RestClient::create)
            .withBean("localEmbeddingRestClient", RestClient.class, RestClient::create)
            .withBean(EmbeddingProperties.class,
                    () -> new EmbeddingProperties("local", "b", "s", "m", 1024, 64))
            .withUserConfiguration(LocalEmbeddingDataProvider.class, OpenAiEmbeddingDataProvider.class);

    @Test
    void defaultsToLocalProvider() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(EmbeddingProvider.class);
            assertThat(context.getBean(EmbeddingProvider.class)).isInstanceOf(LocalEmbeddingDataProvider.class);
        });
    }

    @Test
    void selectsOpenAiWhenConfigured() {
        runner.withPropertyValues("devbooks.embedding.provider=openai").run(context -> {
            assertThat(context).hasSingleBean(EmbeddingProvider.class);
            assertThat(context.getBean(EmbeddingProvider.class)).isInstanceOf(OpenAiEmbeddingDataProvider.class);
        });
    }
}
