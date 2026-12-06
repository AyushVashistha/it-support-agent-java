package com.acme.itsupport.data;

import com.acme.itsupport.domain.KbArticle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Loads knowledge-base articles from *.md files. The first heading line is the title. */
public final class MarkdownArticleLoader {

    private MarkdownArticleLoader() {
    }

    public static List<KbArticle> load(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(p -> p.toString().endsWith(".md"))
                    .sorted()
                    .map(MarkdownArticleLoader::read)
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read knowledge base folder " + folder, e);
        }
    }

    private static KbArticle read(Path file) {
        try {
            String content = Files.readString(file);
            String title = content.lines().findFirst().orElse(file.getFileName().toString())
                    .replaceFirst("^#+\\s*", "").trim();
            return new KbArticle(file.getFileName().toString(), title, content);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read article " + file, e);
        }
    }
}
