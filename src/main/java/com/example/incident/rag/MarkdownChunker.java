package com.example.incident.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a Markdown document into chunks that are each about one topic.
 * Cuts at headings first. A section that is still too long is cut between paragraphs,
 * and the last paragraph is repeated in the next chunk so that context is not lost at the cut.
 */
final class MarkdownChunker {

  record Chunk(String section, String text) {}

  private final int maxWords;

  MarkdownChunker(int maxWords) {
    this.maxWords = maxWords;
  }

  List<Chunk> split(String markdown) {
    String normalized = markdown.replace("\r\n", "\n");
    String title = normalized.lines().filter(l -> l.startsWith("# ")).findFirst().map(l -> l.substring(2).strip()).orElse("");
    List<Chunk> chunks = new ArrayList<>();
    for (String part : normalized.split("(?m)^## ")) {
      int lineEnd = part.indexOf('\n');
      if (part.startsWith("# ") || lineEnd < 0) {
        continue; // the document title, or a heading without text
      }
      String section = part.substring(0, lineEnd).strip();
      for (String body : splitLongSection(part.substring(lineEnd).strip())) {
        // The title and heading travel with every chunk, because it is read without its neighbours.
        chunks.add(new Chunk(section, title + " > " + section + "\n" + body));
      }
    }
    return chunks;
  }

  private List<String> splitLongSection(String body) {
    List<String> result = new ArrayList<>();
    List<String> current = new ArrayList<>();
    for (String paragraph : body.split("\n\\s*\n")) {
      if (!current.isEmpty() && words(String.join(" ", current)) + words(paragraph) > maxWords) {
        result.add(String.join("\n\n", current));
        current = new ArrayList<>(List.of(current.getLast())); // overlap
      }
      current.add(paragraph.strip());
    }
    result.add(String.join("\n\n", current));
    return result;
  }

  static int words(String text) {
    return text.isBlank() ? 0 : text.strip().split("\\s+").length;
  }
}
