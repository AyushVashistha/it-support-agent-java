package com.acme.itsupport.data;

import com.acme.itsupport.common.Slug;
import com.acme.itsupport.domain.KbArticle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The knowledge-base articles: the curated folder (KB_DIR) plus articles added from the UI,
 * which are saved as Markdown files in a separate uploads folder.
 */
public class KnowledgeBase {

    private static final int MAX_TITLE = 120;
    private static final int MAX_CONTENT = 20_000;

    private final Path kbDir;
    private final Path uploadsDir;
    private List<KbArticle> articles;
    private long version;

    public KnowledgeBase(Path kbDir, Path uploadsDir) {
        this.kbDir = kbDir;
        this.uploadsDir = uploadsDir;
        reload();
    }

    public synchronized List<KbArticle> articles() {
        return articles;
    }

    /** Changes whenever an article is added. */
    public synchronized long version() {
        return version;
    }

    public synchronized KbArticle add(String title, String content) {
        String cleanTitle = title == null ? "" : title.replaceAll("\\s+", " ").trim();
        String cleanContent = content == null ? "" : content.strip();
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            throw new IllegalArgumentException("title and content are required");
        }
        if (cleanTitle.length() > MAX_TITLE || cleanContent.length() > MAX_CONTENT) {
            throw new IllegalArgumentException("title must be at most " + MAX_TITLE
                    + " characters and content at most " + MAX_CONTENT);
        }
        String fileName = uniqueFileName(Slug.of(cleanTitle).isEmpty() ? "article" : Slug.of(cleanTitle));
        try {
            Files.createDirectories(uploadsDir);
            Files.writeString(uploadsDir.resolve(fileName), "# " + cleanTitle + "\n\n" + cleanContent + "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot save article " + fileName, e);
        }
        reload();
        version++;
        return articles.stream().filter(a -> a.id().equals(fileName)).findFirst().orElseThrow();
    }

    private String uniqueFileName(String base) {
        String name = base + ".md";
        for (int i = 2; Files.exists(kbDir.resolve(name)) || Files.exists(uploadsDir.resolve(name)); i++) {
            name = base + "_" + i + ".md";
        }
        return name;
    }

    private void reload() {
        List<KbArticle> all = new ArrayList<>(MarkdownArticleLoader.load(kbDir));
        if (Files.isDirectory(uploadsDir)) {
            all.addAll(MarkdownArticleLoader.load(uploadsDir));
        }
        articles = List.copyOf(all);
    }
}
