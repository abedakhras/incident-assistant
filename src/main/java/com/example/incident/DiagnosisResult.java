package com.example.incident;

/** התשובה של המודל, יחד עם מה שהיא עלתה: טוקנים וזמן. */
public record DiagnosisResult(
    ErrorDiagnosis diagnosis,
    String model,
    Integer inputTokens,
    Integer outputTokens,
    long millis) {}
