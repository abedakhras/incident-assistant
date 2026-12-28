package com.example.incident;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class DiagnosisController {

  private static final int MAX_LOG_CHARS = 20_000;

  private final DiagnosisService service;

  public DiagnosisController(DiagnosisService service) {
    this.service = service;
  }

  @PostMapping(value = "/diagnose", consumes = MediaType.TEXT_PLAIN_VALUE)
  public DiagnosisResult diagnose(@RequestBody String log,
                                  @RequestParam(defaultValue = "0") double temperature) {
    if (log.isBlank() || log.length() > MAX_LOG_CHARS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Log must be 1 to 20000 characters");
    }
    if (!(temperature >= 0 && temperature <= 2)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Temperature must be between 0 and 2");
    }
    return service.diagnose(log, temperature);
  }
}
