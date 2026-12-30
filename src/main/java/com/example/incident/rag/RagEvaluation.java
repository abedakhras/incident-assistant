package com.example.incident.rag;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Scores retrieval and answers separately, against questions whose answers are known. */
@Service
@Profile("rag")
class RagEvaluation {

  /** The section is null when the runbook has no answer. The model should then say so. */
  record Question(String set, String question, String section, String answerPattern) {
    boolean answerable() {
      return section != null;
    }

    boolean accepts(String answer) {
      return answer != null && Pattern.compile(answerPattern, Pattern.CASE_INSENSITIVE).matcher(answer).find();
    }
  }

  /** The rank starts at 1. Zero means that the right section was not retrieved. */
  record Result(String question, String expectedSection, List<String> foundSections, int rank,
                String answer, Boolean answerCorrect, long millis) {}

  private final RunbookService runbook;
  private final List<Question> questions;

  RagEvaluation(RunbookService runbook, JsonMapper json,
                @Value("classpath:rag/eval-questions.json") Resource file) throws IOException {
    this.runbook = runbook;
    try (var in = file.getInputStream()) {
      this.questions = json.readValue(in, new TypeReference<List<Question>>() {});
    }
  }

  List<Question> questions() {
    return questions;
  }

  /** Runs one question. The chat model is called only when withAnswer is true, and always uses hybrid search. */
  Result run(int index, boolean withAnswer, HybridSearch.Mode mode) {
    Question q = questions.get(index);
    long start = System.nanoTime();
    RunbookService.Answer answer = withAnswer ? runbook.answer(q.question()) : null;
    var chunks = withAnswer ? answer.chunks() : runbook.search(q.question(), mode);
    List<String> found = chunks.stream().map(RunbookService.ChunkMatch::section).toList();
    int rank = q.answerable() ? found.indexOf(q.section()) + 1 : 0;
    return new Result(q.question(), q.section(), found, rank,
        withAnswer ? answer.answer() : null, withAnswer ? q.accepts(answer.answer()) : null,
        (System.nanoTime() - start) / 1_000_000);
  }
}
