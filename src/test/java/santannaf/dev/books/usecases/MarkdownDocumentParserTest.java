package santannaf.dev.books.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.InvalidMarkdownFormatException;

class MarkdownDocumentParserTest {

    private final MarkdownDocumentParser parser = new MarkdownDocumentParser();

    private static final String MD = """
            # Fundamentals Of Software Architecture

            <!-- extractor: marker -->
            <!-- source: input/books/Fundamentals_of_Software_Architecture.pdf -->
            <!-- language: pt-BR -->
            <!-- translated-from: en -->

            ---

            ## Prefácio: Invalidando Axiomas <!-- pages: 15-20 -->

            Corpo do prefácio.

            ## Capítulo 1: Introdução <!-- pages: 21-42 -->

            Texto do capítulo 1.

            ```java
            var x = 1;
            ```

            Mais texto.

            ## Capítulo 2: Modularidade <!-- pages: 43-56 -->

            Texto do capítulo 2.
            """;

    @Test
    void parsesHeader() {
        Document doc = parser.parse("Fundamentals_of_Software_Architecture", "/shared/x/document.md", MD);

        assertThat(doc.book()).isEqualTo("Fundamentals_of_Software_Architecture");
        assertThat(doc.extractorUsed()).isEqualTo(ExtractorName.MARKER);
        assertThat(doc.sourcePdfPath()).isEqualTo("input/books/Fundamentals_of_Software_Architecture.pdf");
        assertThat(doc.language()).isEqualTo("pt-BR");
        assertThat(doc.markdownPath()).isEqualTo("/shared/x/document.md");
    }

    @Test
    void parsesChaptersInOrderWithPagesAndKind() {
        Document doc = parser.parse("b", "/md", MD);

        assertThat(doc.chapterCount()).isEqualTo(3);
        DocumentChapter preface = doc.chapters().get(0);
        assertThat(preface.ordinal()).isEqualTo(0);
        assertThat(preface.kind()).isEqualTo(ChapterKind.PREFACE);
        assertThat(preface.number()).isNull();
        assertThat(preface.title()).isEqualTo("Invalidando Axiomas");
        assertThat(preface.pageFrom()).isEqualTo(15);
        assertThat(preface.pageTo()).isEqualTo(20);

        DocumentChapter chapter1 = doc.chapters().get(1);
        assertThat(chapter1.kind()).isEqualTo(ChapterKind.CHAPTER);
        assertThat(chapter1.number()).isEqualTo(1);
        assertThat(chapter1.title()).isEqualTo("Introdução");
        assertThat(chapter1.pageFrom()).isEqualTo(21);
        assertThat(chapter1.pageTo()).isEqualTo(42);

        assertThat(doc.chapters().get(2).number()).isEqualTo(2);
    }

    @Test
    void parsesPrefaceWithoutColonOrTitle() {
        // Caso real (A Philosophy of Software Design): prefácio sem ':' e sem título;
        // headings de seção (## ...) que não começam com Capítulo/Prefácio viram corpo, não capítulo.
        String md = """
                # A Philosophy Of Software Design

                <!-- extractor: marker -->
                <!-- source: input/books/A_PHILOSOPHY_OF_SOFTWARE_DESIGN.pdf -->
                <!-- language: pt-BR -->

                ---

                ## Prefácio <!-- pages: 10-199 -->

                Corpo do prefácio.

                ## A natureza da complexidade

                Texto de seção.
                """;
        Document doc = parser.parse("A_PHILOSOPHY_OF_SOFTWARE_DESIGN", "/md", md);

        assertThat(doc.chapterCount()).isEqualTo(1);
        DocumentChapter preface = doc.chapters().get(0);
        assertThat(preface.kind()).isEqualTo(ChapterKind.PREFACE);
        assertThat(preface.number()).isNull();
        assertThat(preface.title()).isEmpty();
        assertThat(preface.pageFrom()).isEqualTo(10);
        assertThat(preface.pageTo()).isEqualTo(199);
        assertThat(preface.content()).contains("## A natureza da complexidade");
    }

    @Test
    void preservesFencedCodeInChapterBody() {
        Document doc = parser.parse("b", "/md", MD);
        assertThat(doc.chapters().get(1).content()).contains("```java").contains("var x = 1;");
    }

    @Test
    void failsWhenNoChapters() {
        String md = "# Title\n\n<!-- extractor: marker -->\n<!-- source: x.pdf -->\n\n---\n\nsem capítulos\n";
        assertThatThrownBy(() -> parser.parse("b", "/md", md))
                .isInstanceOf(InvalidMarkdownFormatException.class);
    }

    @Test
    void failsWhenExtractorMissingOrInvalid() {
        String md = "# Title\n\n<!-- extractor: bogus -->\n\n---\n\n## Capítulo 1: X <!-- pages: 1-2 -->\n\nbody\n";
        assertThatThrownBy(() -> parser.parse("b", "/md", md))
                .isInstanceOf(InvalidMarkdownFormatException.class);
    }
}
