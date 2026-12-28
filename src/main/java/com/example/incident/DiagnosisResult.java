package com.example.incident;

/** The diagnosis plus what it cost: tokens and latency. */
public record DiagnosisResult(
    ErrorDiagnosis diagnosis,
    String model,
    Integer inputTokens,
    Integer outputTokens,
    long millis) {}
