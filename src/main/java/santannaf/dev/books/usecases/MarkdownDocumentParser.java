package santannaf.dev.books.usecases;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import santannaf.dev.books.entities.ChapterKind;
import santannaf.dev.books.entities.Document;
import santannaf.dev.books.entities.DocumentChapter;
import santannaf.dev.books.entities.ExtractorName;
import santannaf.dev.books.exceptions.InvalidMarkdownFormatException;

/**
 * Parser do document.md por capítulo (domínio puro, sem framework).
 *
 * Cabeçalho: {@code <!-- extractor -->}, {@code <!-- source -->}, {@code <!-- language -->}.
 * Corpo: headings {@code ## Capítulo N: <título> <!-- pages: a-b -->} e {@code ## Prefácio: ...}.
 */
public final class MarkdownDocumentParser {

    private static final Pattern EXTRACTOR = Pattern.compile("<!--\\s*extractor:\\s*([\\w-]+)\\s*-->");
    private static final Pattern SOURCE = Pattern.compile("<!--\\s*source:\\s*(.*?)\\s*-->");
    private static final Pattern LANGUAGE = Pattern.compile("<!--\\s*language:\\s*(.*?)\\s*-->");
    // O ':' é opcional: prefácio/capítulo sem título sai como "## Prefácio <!-- pages: a-b -->"
    // (sem ':'); com título sai como "## Capítulo 1: Título <!-- pages: a-b -->".
    private static final Pattern CHAPTER_HEADING = Pattern.compile(
            "(?m)^##\\s+(?:(Cap[íi]tulo)\\s+(\\d+)|(Pref[áa]cio))\\s*:?\\s*(.*?)"
                    + "\\s*(?:<!--\\s*pages:\\s*(\\d+)\\s*-\\s*(\\d+)\\s*-->)?\\s*$");

    public Document parse(String book, String markdownPath, String text) {
        ExtractorName extractor = parseExtractor(text);
        String source = firstGroup(SOURCE, text);
        String language = firstGroup(LANGUAGE, text);

        List<MatchResult> headings = new ArrayList<>();
        Matcher matcher = CHAPTER_HEADING.matcher(text);
        while (matcher.find()) {
            headings.add(matcher.toMatchResult());
        }
        if (headings.isEmpty()) {
            throw new InvalidMarkdownFormatException(
                    "no chapters (## Capítulo/## Prefácio) found in document.md for book " + book);
        }

        List<DocumentChapter> chapters = new ArrayList<>();
        for (int i = 0; i < headings.size(); i++) {
            MatchResult head = headings.get(i);
            boolean preface = head.group(3) != null;
            ChapterKind kind = preface ? ChapterKind.PREFACE : ChapterKind.CHAPTER;
            Integer number = preface ? null : Integer.valueOf(head.group(2));
            String title = head.group(4) == null ? "" : head.group(4).trim();
            Integer pageFrom = head.group(5) == null ? null : Integer.valueOf(head.group(5));
            Integer pageTo = head.group(6) == null ? null : Integer.valueOf(head.group(6));

            int contentStart = head.end();
            int contentEnd = (i + 1 < headings.size()) ? headings.get(i + 1).start() : text.length();
            String content = text.substring(contentStart, contentEnd).strip();

            chapters.add(new DocumentChapter(i, kind, number, title, pageFrom, pageTo, content));
        }

        return new Document(null, book, source, extractor, language, markdownPath, chapters);
    }

    private static ExtractorName parseExtractor(String text) {
        String raw = firstGroup(EXTRACTOR, text);
        ExtractorName extractor = raw == null ? null : safeExtractor(raw);
        if (extractor == null) {
            throw new InvalidMarkdownFormatException(
                    "missing or unrecognized <!-- extractor --> in document.md header");
        }
        return extractor;
    }

    private static ExtractorName safeExtractor(String raw) {
        try {
            return ExtractorName.fromWire(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }
}
