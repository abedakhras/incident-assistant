package com.example.incident.rag;

import java.util.Map;
import org.springframework.ai.document.Document;

/** Creates documents whose vector is built from the text alone. */
final class SearchableText {

  private SearchableText() {}

  /**
   * Spring AI adds the metadata to the text before embedding it. Map.of has a different order in every run,
   * so the vectors and the search results would change each time the application starts.
   */
  static Document document(String id, String text, Map<String, Object> metadata) {
    Document document = new Document(id, text, metadata);
    document.setContentFormatter((d, mode) -> d.getText());
    return document;
  }
}
