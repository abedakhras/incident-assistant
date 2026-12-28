package com.example.incident.rag;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("rag")
class RagController {

  private static final int MAX_LOG_CHARS = 5_000;

  private final RagService service;

  RagController(RagService service) {
    this.service = service;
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

  private static String valid(String log) {
    if (log.isBlank() || log.length() > MAX_LOG_CHARS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Log must be 1 to 5000 characters");
    }
    return log;
  }
}
