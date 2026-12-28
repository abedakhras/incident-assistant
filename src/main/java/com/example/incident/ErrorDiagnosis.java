package com.example.incident;

import java.util.List;

/** מבנה התשובה. Spring AI הופך אותו ל-JSON Schema ושולח אותו למודל יחד עם השאלה. */
public record ErrorDiagnosis(
    String rootCause,
    Severity severity,
    String suggestedFix,
    List<String> nextChecks) {

  public enum Severity { LOW, MEDIUM, HIGH }
}
