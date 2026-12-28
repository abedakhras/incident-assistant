package com.example.incident.rag;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("rag")
class RagController {

  private static final int MAX_LOG_CHARS = 5_000;

  private final RagService service;
  private final RunbookService runbook;

  RagController(RagService service, RunbookService runbook) {
    this.service = service;
    this.runbook = runbook;
  }

  /** Retrieval only. Fast, because the chat model is not called. */
  @PostMapping(value = "/rag/search", consumes = MediaType.TEXT_PLAIN_VALUE)
  List<RagService.Match> search(@RequestBody String log) {
    return service.search(valid(log));
  }

  @PostMapping(value = "/rag/diagnose", consumes = MediaType.TEXT_PLAIN_VALUE)
  RagService.RagResult diagnose(@RequestBody String log) {
    return service.diagnose(valid(log));
  }

  /** Compares embedding the whole runbook with searching its chunks. The chat model is not called. */
  @PostMapping(value = "/rag/chunks", consumes = MediaType.TEXT_PLAIN_VALUE)
  RunbookService.Comparison chunks(@RequestBody String question) {
    return runbook.compare(valid(question));
  }

  /** Answers from the runbook, or from the model alone when useRunbook is false. */
  @PostMapping(value = "/rag/ask", consumes = MediaType.TEXT_PLAIN_VALUE)
  RunbookService.Answer ask(@RequestBody String question, @RequestParam(defaultValue = "true") boolean useRunbook) {
    return useRunbook ? runbook.answer(valid(question)) : runbook.answerWithoutRunbook(valid(question));
  }

  private static String valid(String log) {
    if (log.isBlank() || log.length() > MAX_LOG_CHARS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Text must be 1 to 5000 characters");
    }
    return log;
  }
}
