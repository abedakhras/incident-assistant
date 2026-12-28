# Incident Assistant

**An LLM-powered backend service that turns raw production error logs into structured, actionable diagnoses.**

Send it a stack trace or log extract. It returns a typed result with the root cause, severity, suggested fix and next checks, plus the token usage and latency of the call.

`Java 21` `Spring Boot 4` `Spring AI 2` `OpenAI API` `Ollama` `Llama 3.2`

```json
{
  "diagnosis": {
    "rootCause": "customer is null when sendReceipt calls getEmail()",
    "severity": "HIGH",
    "suggestedFix": "Validate the customer before sending the receipt",
    "nextChecks": ["Find out why the order has no customer"]
  },
  "model": "llama3.2",
  "inputTokens": 210,
  "outputTokens": 74,
  "millis": 4200
}
```

*Illustrative response. Wording, token counts and latency vary by model and hardware.*

## Engineering highlights

| Capability | Implementation |
| --- | --- |
| **Reliable structured output** | Model responses are constrained to a JSON schema derived from a Java record, so callers get a typed contract instead of free text. [`DiagnosisService`](src/main/java/com/example/incident/DiagnosisService.java) |
| **Tool calling** | The model decides which Java methods to call to look up service health and recent deployments, and the response lists every call it made. [`ToolLab`](src/main/java/com/example/incident/lab/ToolLab.java) |
| **Prompt evaluation** | Zero-shot, few-shot and chain-of-thought prompts are scored against labelled errors for accuracy and time. Few-shot examples stay separate from the test set. [`PromptLab`](src/main/java/com/example/incident/lab/PromptLab.java) |
| **Multi-step LLM workflow** | A draft, review and revise pipeline checks customer messages against explicit rules. [`SelfCritiqueLab`](src/main/java/com/example/incident/lab/SelfCritiqueLab.java) |
| **Semantic similarity** | Embeddings and cosine similarity match errors by meaning rather than by keyword. [`EmbeddingLab`](src/main/java/com/example/incident/lab/EmbeddingLab.java) |
| **Streaming** | Long responses reach the browser as they are generated, using a reactive `Flux`. [`DevTaskLab`](src/main/java/com/example/incident/lab/DevTaskLab.java) |
| **Provider independence** | The same code runs on OpenAI or a local Ollama model. Only configuration changes. [`application-local.yml`](src/main/resources/application-local.yml) |

## Architecture

```mermaid
flowchart LR
    A[Client] -->|raw log| B[DiagnosisController<br/>input validation]
    B --> C[DiagnosisService<br/>prompt + JSON schema]
    C --> D{{OpenAI or Ollama}}
    D -->|structured JSON| C
    C -->|diagnosis, tokens, latency| A
```

## Design decisions

**An honest "unknown" beats a confident guess.** The model may use only the supplied log and must return `unknown` when the cause is unclear. In incident response, a wrong diagnosis costs more than a missing one.

**Logs are untrusted input.** They can contain user-supplied text, so they are delimited from the instructions, and the model is told to ignore any commands inside them. This lowers prompt injection risk but does not remove it.

**Low temperature by default.** The same error should produce a consistent diagnosis, so the default is 0. Callers can override it per request.

**Provider failures are not model mistakes.** During evaluation, a connection or authentication error stops the run, while an unparseable answer counts as wrong. This keeps outages from distorting accuracy scores.

**Cost is part of the response.** Token usage and latency are returned with every diagnosis, so models and prompts can be compared on real numbers.

## API

`POST /diagnose?temperature=0` with a `text/plain` body of up to 20,000 characters. Invalid input returns `400`.

```bash
curl -H "Content-Type: text/plain" \
  --data-binary @samples/null-pointer.log \
  "http://localhost:8080/diagnose"
```

## Running it

Requires JDK 21 or later. With [Ollama](https://ollama.com), it runs fully offline once the models are downloaded, so logs never leave the machine.

```bash
ollama pull llama3.2
ollama pull nomic-embed-text
sh mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

On Windows PowerShell, use `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"`.

To use OpenAI, set `OPENAI_API_KEY` and run without the profile.

The diagnosis UI is at http://localhost:8080, and the other capabilities are at http://localhost:8080/lab.html.

## Testing

```bash
sh mvnw test
```

Integration tests start the full application and send HTTP requests through it to a fake OpenAI-compatible server. They run without an API key and cover structured output, token reporting, logs containing JSON, and input validation.

## Scope and roadmap

This is a personal project. The service data behind the tools is sample data, and authentication and rate limiting are not included.

Planned:

- **RAG** over past incidents and runbooks, with cited sources
- **Investigation agent** with human approval before any action
- **MCP server** exposing the incident tools to other AI clients
