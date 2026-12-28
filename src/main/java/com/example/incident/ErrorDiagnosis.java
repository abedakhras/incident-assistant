package com.example.incident;

import java.util.List;

/** Response contract. Spring AI derives the JSON schema sent to the model from this record. */
public record ErrorDiagnosis(
    String rootCause,
    Severity severity,
    String suggestedFix,
    List<String> nextChecks) {

  public enum Severity { LOW, MEDIUM, HIGH }
}
