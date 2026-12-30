# Incident Assistant

**An LLM-powered backend service that turns raw production error logs into structured, actionable diagnoses.**

Send it a stack trace or log extract. It returns a typed result with the root cause, severity, suggested fix and next checks, plus the token usage and latency of the call.

`Java 21` `Spring Boot 4` `Spring AI 2` `RAG` `PostgreSQL + pgvector` `OpenAI API` `Ollama` `Llama 3.2`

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

## Answers from company knowledge (RAG)

The model does not know this company's incidents or procedures. So the service finds the relevant past incidents or runbook sections by meaning, using vector search in PostgreSQL. It adds that text to the prompt, and the model answers from it.

**1. Build the knowledge base**

```mermaid
flowchart LR
    J["Closed Jira incident<br/>or updated runbook"] -.-> C["Chunk"]
    C --> E["Embed"]
    E --> V[("PostgreSQL<br/>+ pgvector")]
```

The dashed step is planned. Today the service indexes sample files from the repository at startup.

**2. Answer from it**

```mermaid
flowchart LR
    Q["Question"] --> M["Search by meaning<br/>vectors"]
    Q --> W["Search by exact words<br/>PostgreSQL full text"]
    M --> F["Merge<br/>best 3"]
    W --> F
    F --> A["Augment<br/>the prompt"]
    A --> G["Generate<br/>LLM answer"]
```

Questions about the runbook use this hybrid search. Vectors understand different wording, and exact words catch identifiers such as `PAY-1001`, which carry no meaning for an embedding model. The two ranked lists are merged with reciprocal rank fusion in [`HybridSearch`](src/main/java/com/example/incident/rag/HybridSearch.java). Error logs are matched with past incidents by meaning only.

The same model, with and without RAG:

| Input | Without RAG | With RAG |
| --- | --- | --- |
| Log: `HikariPool-1 - Connection is not available` | `unknown` | Connection pool too small. Raise it to 50, as in incident INC-101 |
| "How do I go back to the previous version?" | Suggests the "History" feature of a text editor | Open the release page, choose the previous version and select Redeploy |

*Summarised from runs with Llama 3.2 on sample data.*

**3. Measure it**

Search and answers are scored separately, on questions with known answers.

| 31 questions with an answer in the runbook | Meaning only | Exact words only | Hybrid (default) | Hybrid and reranking |
| --- | --- | --- | --- | --- |
| Right section in the top 3 | 30 | 29 | 30 | 30 |
| Right section first | 25 | 19 | **26** | **26** |
| Error codes: right section in the top 3 (of 5) | 4 | **5** | **5** | **5** |
| Correct answers from the model | 26 | not tested | 25 | 26 |
| Average search time | not measured | not measured | 0.06 s | 0.27 s |

On six more questions that the runbook does not cover, the model said so every time, in all three modes that were tested.

What the measurements led to:

- **Hybrid search is the default.** Overall it scores the same as search by meaning, but it finds every error code, which matters in incident response.
- **Reranking is available but off.** A cross-encoder ([`Reranker`](src/main/java/com/example/incident/rag/Reranker.java)) reads the question and each candidate together. It fixed one question and lost another, and made search about four times slower. With only nine chunks there is little to reorder, so it should be measured again on a larger knowledge base.
- **The model is now the weak point.** Most wrong answers had the right section in the prompt: Llama 3.2 refused, or confused two numbers in the same section.
- **A better prompt helped.** On the first 17 questions, the first prompt gave 13 correct answers. Three of the four errors were refusals because the wording was different, so the prompt now says to match by meaning.
- **Sources come from the search, not from the model.** The model sometimes named the wrong section. The response now lists the sections that the model was given.
- **Evaluation exposed an indexing bug.** Metadata was embedded together with the text, in an order that changed at every start, so scores changed too. Now only the text is embedded.

*Llama 3.2 at temperature 0, on one machine. The sets are small and answers are checked by pattern, so differences of one or two questions are not meaningful.*

<details>
<summary><b>The first 20 questions, with the first prompt</b></summary>

| Question | Expected section | Search position | Model answer (shortened) |
| --- | --- | --- | --- |
| When should I cancel a release that has just gone out? | Deploying and rolling back | 1 | ✗ Said it is not covered. Expected: error rate above 2% |
| How do I return to the version that worked? | Deploying and rolling back | 1 | ✓ Choose the previous version and select Redeploy |
| How many servers should I update at the same time? | Deploying and rolling back | 2 | ✗ Said it is not covered. Expected: one at a time |
| How large can the connection pool be? | Database connections run out | 1 | ✗ 200. Expected: 50 for each instance |
| How many connections does the database accept altogether? | Database connections run out | 1 | ✓ 200 |
| The connection problem is fixed. How long should I keep watching? | Database connections run out | 1 | ✓ 30 minutes |
| The bank is down. Can we still accept payments? | Bank provider is slow or down | 1 | ✓ Turn on queue mode and charge later |
| How long must the bank be healthy before I switch queue mode off? | Bank provider is slow or down | 1 | ✓ 15 minutes |
| The buyer's card was debited two times. What now? | Customer was charged twice | 1 | ✓ Match both charges and refund the later one |
| When will the buyer see the refunded money? | Customer was charged twice | 1 | ✓ Three to five days |
| In which month does the bank certificate expire? | Certificates and API keys | 1 | ✓ March |
| How often do we replace API keys? | Certificates and API keys | 1 | ✓ Every 90 days |
| I changed an API key. How long does the old one keep working? | Certificates and API keys | 1 | ✓ 24 hours |
| The money was taken but the order still shows as unpaid. Where do I look? | Kafka events are missing | 2 | ✗ Said it is not covered. Expected: the outbox table |
| Is it safe to publish the same event again? | Kafka events are missing | 1 | ✓ Yes, consumers ignore duplicates |
| It is 3 AM and payments are failing. Who do I wake up? | Who to contact | 1 | ✓ The on-call engineer |
| We think card numbers were leaked. Who should know first? | Who to contact | 1 | ✓ The security team |
| What is the database password? | None | - | ✓ Said it is not covered |
| How do I add support for a new currency? | None | - | ✓ Said it is not covered |
| What is the phone number of the bank? | None | - | ✓ Said it is not covered |

Position 1 means that the right section was the closest match. All three matches go into the prompt. These results are from before hybrid search and the indexing fix.

</details>

**[How the RAG pipeline works](docs/rag.md)** covers each step, the code behind it, measured similarity scores and where it can fail.

## Engineering highlights

| Capability | Implementation |
| --- | --- |
| **Reliable structured output** | Model responses are constrained to a JSON schema derived from a Java record, so callers get a typed contract instead of free text. [`DiagnosisService`](src/main/java/com/example/incident/DiagnosisService.java) |
| **Retrieval-augmented generation (RAG)** | Finds similar past incidents in PostgreSQL with pgvector, adds them to the prompt, and returns a diagnosis with verified source IDs. [`RagService`](src/main/java/com/example/incident/rag/RagService.java) |
| **Question answering over documents** | Splits a long runbook into chunks by topic, retrieves the best ones with hybrid search and answers only from them. [`MarkdownChunker`](src/main/java/com/example/incident/rag/MarkdownChunker.java) |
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

**The similarity threshold was measured, not guessed.** With `nomic-embed-text`, eight errors that match a past incident scored 0.66 to 0.87, and everyday text scored up to 0.41, so the cutoff is 0.55. If nothing passes it, the model is not called. Vague log lines can still score up to 0.62, so the model must also answer `unknown` when no incident fits.

**Chunks follow the document's structure.** The runbook is cut at headings, because each section covers one problem. Sections over 120 words are split between paragraphs, with one paragraph repeated. Every chunk keeps the document title and heading. On all 31 test questions, the best chunk scored higher than a single vector for the whole document.

**Citations are checked in code.** The model may cite only incidents that were actually retrieved. In testing, Llama 3.2 sometimes answered `unknown` and still suggested a fix from an unrelated incident, so the service discards that fix.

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

### With RAG

RAG needs PostgreSQL with pgvector. The compose file starts one on port 5433:

```bash
docker compose up -d
sh mvnw spring-boot:run -Dspring-boot.run.profiles=local,rag
```

Open http://localhost:8080/rag.html to see each step: the incidents found, the prompt sent and the answer. http://localhost:8080/chunks.html answers questions from a long runbook, and can ask the same model without the runbook for comparison. http://localhost:8080/eval.html runs the evaluation. Its reranking option downloads a 23 MB model on first use. The endpoints are `POST /rag/search`, `POST /rag/diagnose`, `POST /rag/ask` and `POST /rag/chunks`. The table is created automatically, and the bundled incidents and runbook are sample data.

To use OpenAI, set `OPENAI_API_KEY` and run without the `local` profile. The RAG table is sized for `nomic-embed-text`, so RAG with OpenAI also needs `dimensions: 1536` and a new table.

The diagnosis UI is at http://localhost:8080, and the other capabilities are at http://localhost:8080/lab.html.

## Testing

```bash
sh mvnw test
```

Integration tests start the full application and send HTTP requests through it to a fake OpenAI-compatible server. They run without an API key and cover structured output, token reporting, logs containing JSON, input validation, document chunking, rank fusion, sources, and the RAG rules for prompts, citations and unmatched errors. They do not need a database.

## Scope and roadmap

This is a personal project. The service data behind the tools and the past incidents are sample data, and authentication and rate limiting are not included.

Planned:

- **Continuous ingestion** from Jira and runbook changes, so new incidents become searchable without a restart ([design](docs/rag.md#keeping-the-knowledge-current))
- **Query rewriting**, so vague follow-up questions can be searched ([design](docs/rag.md#planned-query-rewriting))
- **Runbook chunks** as a second source for diagnosis
- **Investigation agent** with human approval before any action
- **MCP server** exposing the incident tools to other AI clients
