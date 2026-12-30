package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class HybridSearchTest {

  private static Document doc(String id) {
    return new Document(id, "text of " + id, Map.of());
  }

  @Test
  void documentFoundByBothSearchesWins() {
    var hits = HybridSearch.fuse(List.of(doc("a"), doc("b"), doc("c")), List.of(doc("b"), doc("d")));
    assertThat(hits).extracting(h -> h.document().getId()).startsWith("b");
    assertThat(hits.getFirst().meaningRank()).isEqualTo(2);
    assertThat(hits.getFirst().wordsRank()).isEqualTo(1);
    assertThat(hits).hasSize(4);
  }

  @Test
  void keepsTheMeaningOrderWhenNoWordMatches() {
    assertThat(HybridSearch.fuse(List.of(doc("a"), doc("b")), List.of()))
        .extracting(h -> h.document().getId()).containsExactly("a", "b");
  }

  @Test
  void keepsErrorCodesTogetherAndDropsQueryOperators() {
    assertThat(HybridSearch.toTsQuery("What is PAY-1001? it's ' | & !"))
        .isEqualTo("'What' | 'is' | 'PAY-1001' | 'it' | 's'");
    assertThat(HybridSearch.toTsQuery("?! --")).isEmpty();
  }
}
