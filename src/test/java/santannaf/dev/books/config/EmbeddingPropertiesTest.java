package santannaf.dev.books.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EmbeddingPropertiesTest {

    @Test
    void appliesLocalDefaults() {
        EmbeddingProperties props = new EmbeddingProperties(null, null, null, null, 0, 0);

        assertThat(props.provider()).isEqualTo("local");
        assertThat(props.baseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(props.serviceUrl()).isEqualTo("http://localhost:8000");
        assertThat(props.model()).isEqualTo("text-embedding-3-small");
        assertThat(props.dimension()).isEqualTo(1024);
        assertThat(props.batchSize()).isEqualTo(64);
    }

    @Test
    void providerIsCaseInsensitive() {
        assertThat(new EmbeddingProperties("OPENAI", null, null, null, 0, 0).provider()).isEqualTo("openai");
    }

    @Test
    void rejectsUnknownProvider() {
        assertThatThrownBy(() -> new EmbeddingProperties("voyage", null, null, null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
