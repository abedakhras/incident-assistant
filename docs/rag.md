# How the RAG pipeline works

The service answers from company documents instead of relying on what the model learned in training. This page follows one question through the runbook pipeline, which has two phases.

## The pipeline

```mermaid
flowchart TB
    subgraph P["Preparation: once, at startup"]
        direction LR
        D["Runbook<br/>571 words"] --> C["Chunk<br/>9 parts"]
        C --> E["Embed<br/>768 numbers each"]
        E --> V[("PostgreSQL<br/>+ pgvector")]
    end
    subgraph Q["Every question"]
        direction LR
        U["Question"] --> R["Retrieve<br/>best 3 chunks,<br/>by meaning and words"]
        R --> A["Augment<br/>chunks + question"]
        A --> G["Generate<br/>Llama 3.2"]
        G --> O["Answer"]
    end
    V -.->|text and vectors| R
```

## Keeping the knowledge current

In daily work, incidents close and runbooks change. A production setup would index each change as it happens:

```mermaid
flowchart LR
    J["Closed Jira incident<br/>or updated runbook"] -.-> C["Chunk"]
    C --> E["Embed"]
    E --> V[("PostgreSQL<br/>+ pgvector")]
```

The dashed step is planned. Today the service indexes sample files from the repository at startup.

The planned Jira job has three steps:

1. **Fetch:** once a day, ask the Jira API for incidents that were closed or changed since the last successful run.
2. **Prepare:** build one text from the problem, cause and fix, and add metadata such as the service and ticket number. Long tickets are split into chunks.
3. **Store:** embed the text and save it in the same table that the search already uses.

Fetching only the changes keeps each run short and avoids embedding everything again.

- **New incident:** when the ticket closes, its problem, cause and fix are embedded and become searchable.
- **Changed runbook:** its old chunks are deleted before the new ones are added. Otherwise the model could answer from outdated instructions.
- **Stable IDs:** indexing the same incident again updates its row instead of adding a copy.

The deletion of old runbook chunks and the stable IDs are already in the code, in [`RunbookService.run`](../src/main/java/com/example/incident/rag/RunbookService.java) and [`PastIncident`](../src/main/java/com/example/incident/rag/PastIncident.java).

## What each step does

| Step | What happens | Component | Code |
| --- | --- | --- | --- |
| **Chunk** | The document is cut at headings. A section over 120 words is split between paragraphs, and one paragraph is repeated in the next chunk. | Plain Java | [`MarkdownChunker.split`](../src/main/java/com/example/incident/rag/MarkdownChunker.java) |
| **Embed and store** | Each chunk becomes 768 numbers that represent its meaning. The text and the numbers are saved in the same row. | `nomic-embed-text`, pgvector | [`RunbookService.run`](../src/main/java/com/example/incident/rag/RunbookService.java) |
| **Retrieve** | Two searches run: by meaning, with the embedded question, and by exact words, with PostgreSQL full-text search. Their rankings are merged and the best three chunks are kept. | `nomic-embed-text`, pgvector, PostgreSQL | [`HybridSearch.search`](../src/main/java/com/example/incident/rag/HybridSearch.java) |
| **Augment** | The text of those chunks is added to the prompt next to the question. | Plain Java | [`RunbookService.answer`](../src/main/java/com/example/incident/rag/RunbookService.java) |
| **Generate** | The chat model writes an answer from that text, or says that the runbook does not cover the question. | `llama3.2` | [`RunbookService.ask`](../src/main/java/com/example/incident/rag/RunbookService.java) |

Vectors are used only to find text. The chat model never sees them. It receives ordinary text.

## One question, step by step

**Question:** How do I go back to the previous version?

**Retrieve.** The right section scores highest, well above a single vector for the whole document:

| Compared with the question | Similarity | Words |
| --- | --- | --- |
| **Deploying and rolling back** | **0.585** | 63 |
| Database connections run out | 0.468 | 111 |
| Customer was charged twice | 0.442 | 67 |
| *Whole runbook as one vector* | *0.421* | *571* |

**Augment.** The prompt carries 241 words of the runbook instead of 571.

**Generate.** The same model gives two very different answers:

| Without the runbook | With the runbook |
| --- | --- |
| Suggests the "History" feature of a text editor | Open the release page, choose the previous version and select Redeploy |

Scores and answers were measured with `nomic-embed-text` and `llama3.2` at temperature 0.

## How hybrid search merges two lists

Search by meaning returns a cosine similarity and word search returns a text score. These are on different scales, so the scores cannot be added. Reciprocal rank fusion uses only the positions: each list gives a chunk `1 / (60 + position)`, and the points are added.

| Chunk | By meaning | By words | Points |
| --- | --- | --- | --- |
| A | 1st | not found | 1/61 = 0.0164 |
| **B** | **2nd** | **1st** | **1/62 + 1/61 = 0.0325** |

Chunk B wins because both searches support it.

## Reranking

Hybrid search compares the question with text that was indexed in advance. A cross-encoder reads the question and one chunk together, so it can judge relevance more closely, but it must run once for every candidate. That is why it only reorders the short list from the first search:

```mermaid
flowchart LR
    S["Hybrid search<br/>up to 10 candidates"] --> R["Reranker<br/>scores each one<br/>with the question"]
    R --> T["Best 3<br/>to the prompt"]
```

[`Reranker`](../src/main/java/com/example/incident/rag/Reranker.java) runs `ms-marco-MiniLM-L6-v2` inside the Java process with ONNX Runtime, because Ollama has no reranking endpoint. The model is pinned to one revision and checked with a checksum. It did not improve the results on this small runbook, so it is off by default and can be selected on the evaluation page.

## Planned: query rewriting

A question such as "It happened again, what do we do?" has nothing to search for. Query rewriting adds one model call before the search:

```mermaid
flowchart LR
    Q["Vague question<br/>+ conversation"] -.-> W["LLM rewrites it<br/>as a clear question"]
    W -.-> S["Hybrid search"]
    S --> A["LLM answers<br/>from the best 3"]
```

With an earlier message about failed payments, the search could receive "Payments fail because no database connections are free". The dashed steps are not built yet.

The cost is one more model call per question, and a wrong rewrite can send the search in the wrong direction. It would be kept only if it improves the evaluation scores.

## Where the sources come from

The code returns the sections it put in the prompt. A small model can name the wrong section, but this list is always real. It shows what the model was given, not which sentence it used. When the runbook does not cover the question, the list is empty.

## Settings

| Setting | Value | Effect |
| --- | --- | --- |
| `chunk-max-words` | 120 | Smaller chunks are more precise but carry less context |
| Chunks per question | 3 | More chunks give more context, but also more unrelated text and a slower answer |
| `min-similarity` | 0.55 | Used for past incidents: weaker matches are dropped |
| `reranker-directory` | `~/.incident-assistant/reranker` | Where the optional reranking model is stored |
| `dimensions` | 768 | Must match the embedding model. Changing the model means indexing everything again |

## Where it can fail

- **Retrieval fails:** the right chunk is not among the three. The model cannot answer correctly from text it never received.
- **Generation fails:** the right chunk is there, but the model misreads it. Llama 3.2 answered that the connection pool can have 200 connections, which is the database total, instead of 50 per instance.

These are separate problems, so [`RagEvaluation`](../src/main/java/com/example/incident/rag/RagEvaluation.java) scores them separately. The [question set](../src/main/resources/rag/eval-questions.json) gives each question its expected section and a pattern that a correct answer must contain. Some questions have no answer in the runbook, to check that the model says so. A unit test verifies that every expected answer really appears in its section. The [README](../README.md) shows the results.
