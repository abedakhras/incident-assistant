# Incident Assistant

A Spring Boot service that uses an LLM to diagnose production errors. It takes a raw error log and returns a typed result: root cause, severity, suggested fix and next checks, together with token usage and response time.

It runs fully locally with Ollama, or against OpenAI by changing configuration only.

**Stack:** Java 21+, Spring Boot 4, Spring AI 2, Ollama (Llama 3.2, nomic-embed-text), OpenAI-compatible API

## How it works

```mermaid
flowchart LR
    A[Error log] --> B[DiagnosisController]
    B --> C[DiagnosisService]
    C -->|prompt + JSON schema| D[LLM: Ollama or OpenAI]
    D -->|structured JSON| C
    C --> E[Typed diagnosis + tokens + latency]
```

## Design decisions

**Structured output instead of free text.** The response maps to a Java record, `ErrorDiagnosis`. A small local model sometimes returned invalid JSON, so the service uses native structured output to constrain the model to the schema.

**"Unknown" is a valid answer.** The system prompt limits the model to the supplied log and tells it to return `unknown` when the cause is unclear, instead of guessing.

**Logs are untrusted input.** The log is wrapped in delimiters and the model is told to ignore instructions inside it. This reduces prompt injection risk but does not eliminate it.

**The provider is configuration.** Ollama exposes an OpenAI-compatible API, so one client serves both. Switching changes the URL and model name, not the Java code.

**Cost and latency are visible.** Every diagnosis reports input tokens, output tokens and duration.

## LLM experiments

The `lab` package holds small, isolated experiments that sit beside the main service. The UI is at `/lab.html`.

| Area | What it demonstrates |
| --- | --- |
| Prompt strategies | Zero-shot, few-shot and chain of thought, scored on the same labelled tickets for accuracy and time |
| Tool calling | The model calls Java methods to fetch sample deployment and service status; every call is recorded |
| Embeddings | Finding text by meaning rather than by keyword |
| Self-critique | Draft, review and revise in separate model calls |
| Sampling settings | The effect of temperature, top P, penalties and token limits on output |
| Developer tasks | Streaming responses for unit tests, security review, SQL review and Dockerfiles |

## Run locally

Requires JDK 21 or later and [Ollama](https://ollama.com). No API key is needed.

```bash
ollama pull llama3.2
ollama pull nomic-embed-text
sh mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

On Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Open http://localhost:8080, or call the API:

```bash
curl -H "Content-Type: text/plain" \
  --data-binary @samples/null-pointer.log \
  "http://localhost:8080/diagnose?temperature=0"
```

To use OpenAI, set `OPENAI_API_KEY` and run without the `local` profile.

## Tests

```bash
sh mvnw test
```

Tests send real HTTP requests through the service to a fake OpenAI-compatible server, so they need no API key and cost nothing. They cover structured output, token reporting, logs that contain JSON, and input validation.

## Current limitations

- The incident tools use in-memory sample data, not a real monitoring system.
- The labelled ticket set is small, so its scores compare approaches rather than prove accuracy.
- There is no authentication or rate limiting. The service is not intended for public deployment as is.

## Next steps

- Retrieval (RAG) over past incidents and runbooks, with cited sources
- An agent that investigates in several steps and requires human approval before any action
- Exposing the incident tools through MCP
