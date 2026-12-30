package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

class RagEvaluationTest {

  private final RunbookService runbook = mock(RunbookService.class);
  private RagEvaluation evaluation;

  @BeforeEach
  void setUp() throws Exception {
    evaluation = new RagEvaluation(runbook, new JsonMapper(), new ClassPathResource("rag/eval-questions.json"));
  }

  /** Guards the answer key: every expected answer must really be in the section it points to. */
  @Test
  void answerKeyMatchesTheRunbook() throws Exception {
    var text = new ClassPathResource("rag/payment-service-runbook.md").getContentAsString(StandardCharsets.UTF_8);
    var chunks = new MarkdownChunker(120).split(text);
    assertThat(evaluation.questions()).filteredOn(RagEvaluation.Question::answerable).isNotEmpty().allSatisfy(q ->
        assertThat(chunks).as(q.question())
            .anyMatch(c -> c.section().equals(q.section()) && q.accepts(c.text())));
  }

  @Test
  void scoresSearchAndAnswerSeparately() {
    int pool = evaluation.questions().stream().map(RagEvaluation.Question::question).toList()
        .indexOf("How large can the connection pool be?");
    var found = List.of(new RunbookService.ChunkMatch("Who to contact", 0.7, 1, 0, 5, ""),
        new RunbookService.ChunkMatch("Database connections run out", 0.6, 2, 1, 5, ""));
    when(runbook.answer(anyString(), any())).thenReturn(new RunbookService.Answer("Up to 200 in total.", List.of(), found, "", 1));

    var result = evaluation.run(pool, true, HybridSearch.Mode.HYBRID);

    assertThat(result.rank()).isEqualTo(2);
    assertThat(result.answerCorrect()).isFalse();
  }
}
