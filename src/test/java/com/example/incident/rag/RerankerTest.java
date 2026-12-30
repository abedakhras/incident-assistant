package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RerankerTest {

  @Test
  void putsTheHighestScoreFirst() {
    assertThat(Reranker.byScore(List.of(-9.8f, 5.1f, 3.1f))).containsExactly(1, 2, 0);
  }

  @Test
  void keepsTheSearchOrderWhenScoresAreEqual() {
    assertThat(Reranker.byScore(List.of(1f, 1f, 2f))).containsExactly(2, 0, 1);
  }
}
