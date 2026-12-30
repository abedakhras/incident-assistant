package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.MetadataMode;

class SearchableTextTest {

  @Test
  void embedsTheTextWithoutItsMetadata() {
    var document = SearchableText.document("1", "Restart the publisher", Map.of("type", "runbook", "section", "Kafka"));
    assertThat(document.getFormattedContent(MetadataMode.EMBED)).isEqualTo("Restart the publisher");
    assertThat(document.getMetadata()).containsEntry("section", "Kafka");
  }
}
