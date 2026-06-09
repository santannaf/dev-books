package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.Chunk;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.ChunkingOptions;
import santannaf.dev.books.entities.DocumentChapter;

class MarkdownChunkerTest {

    private final MarkdownChunker chunker = new MarkdownChunker(new TokenCounter());
    private final UUID docId = UUID.randomUUID();

    private DocumentChapter chapter(String content) {
        return new DocumentChapter(0, ChapterKind.CHAPTER, 1, "Introdução", 21, 42, content);
    }

    @Test
    void deterministicSameInputSameChunks() {
        String body = ("palavra ".repeat(50)).strip() + "\n\n" + ("outra ".repeat(50)).strip();
        List<Chunk> a = chunker.chunk(docId, List.of(chapter(body)), new ChunkingOptions(20, 5));
        List<Chunk> b = chunker.chunk(docId, List.of(chapter(body)), new ChunkingOptions(20, 5));
        assertThat(a).hasSize(b.size());
        for (int i = 0; i < a.size(); i++) {
            assertThat(a.get(i).content()).isEqualTo(b.get(i).content());
            assertThat(a.get(i).ordinal()).isEqualTo(i);
        }
    }

    @Test
    void inheritsHeadingAndPageFromChapter() {
        List<Chunk> chunks = chunker.chunk(docId, List.of(chapter("um parágrafo curto")), new ChunkingOptions(512, 64));
        assertThat(chunks).isNotEmpty();
        assertThat(chunks.get(0).heading()).isEqualTo("Introdução");
        assertThat(chunks.get(0).pageFrom()).isEqualTo(21);
        assertThat(chunks.get(0).pageTo()).isEqualTo(42);
        assertThat(chunks.get(0).documentId()).isEqualTo(docId);
    }

    @Test
    void ordinalsAreSequentialAcrossChapters() {
        DocumentChapter c1 = new DocumentChapter(0, ChapterKind.PREFACE, null, "Pref", 1, 2, "a ".repeat(60).strip());
        DocumentChapter c2 = new DocumentChapter(1, ChapterKind.CHAPTER, 1, "Um", 3, 4, "b ".repeat(60).strip());
        List<Chunk> chunks = chunker.chunk(docId, List.of(c1, c2), new ChunkingOptions(20, 5));
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).ordinal()).isEqualTo(i);
        }
    }

    @Test
    void fencedCodeBlockWithinLimitStaysWhole() {
        // Bloco de código que cabe no limite continua atômico (não é cortado no meio).
        String code = "```java\n" + ("int x = 1;\n".repeat(3)) + "```";
        String body = "intro\n\n" + code + "\n\nfim";
        List<Chunk> chunks = chunker.chunk(docId, List.of(chapter(body)), new ChunkingOptions(512, 64));
        Chunk codeChunk = chunks.stream().filter(c -> c.content().contains("```java")).findFirst().orElseThrow();
        assertThat(codeChunk.content().split("int x = 1;", -1).length - 1).isEqualTo(3);
    }

    @Test
    void oversizedFencedCodeBlockIsSplitIntoBoundedPieces() {
        // Bloco de código MUITO acima do limite é dividido — nenhum chunk pode exceder maxTokens,
        // senão o embedder estoura (padding do batch → OOM de VRAM no bge-m3 a 8192 tokens).
        int maxTokens = 10;
        TokenCounter counter = new TokenCounter();
        String code = "```java\n" + ("int x = 1;\n".repeat(40)) + "```";
        List<Chunk> chunks = chunker.chunk(docId, List.of(chapter(code)), new ChunkingOptions(maxTokens, 2));
        assertThat(chunks.size()).isGreaterThan(1);
        // todo chunk respeita o limite...
        assertThat(chunks).allSatisfy(c -> assertThat(counter.count(c.content())).isLessThanOrEqualTo(maxTokens));
        // ...e nada do código é perdido (a união dos pedaços preserva as 40 linhas).
        int total = chunks.stream().mapToInt(c -> c.content().split("int x = 1;", -1).length - 1).sum();
        assertThat(total).isEqualTo(40);
    }

    @Test
    void splitsLongTextWithMultipleChunks() {
        String body = "w ".repeat(200).strip();
        List<Chunk> chunks = chunker.chunk(docId, List.of(chapter(body)), new ChunkingOptions(20, 4));
        assertThat(chunks.size()).isGreaterThan(1);
    }

    @Test
    void invalidOptionsRejected() {
        assertThatThrownBy(() -> new ChunkingOptions(10, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkingOptions(10, 20)).isInstanceOf(IllegalArgumentException.class);
    }
}
