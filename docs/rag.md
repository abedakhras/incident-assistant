# How the RAG pipeline works

The service answers from company documents instead of relying on what the model learned in training. This page follows one question through the runbook pipeline, which has two phases.

## The pipeline

```mermaid
flowchart TB
    subgraph P["Preparation: once, at startup"]
        direction LR
        D["Runbook<br/>550 words"] --> C["Chunk<br/>9 parts"]
        C --> E["Embed<br/>768 numbers each"]
        E --> V[("PostgreSQL<br/>+ pgvector")]
    end
    subgraph Q["Every question"]
        direction LR
        U["Question"] --> R["Retrieve<br/>closest 3 chunks"]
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

- **New incident:** when the ticket closes, its problem, cause and fix are embedded and become searchable.
- **Changed runbook:** its old chunks are deleted before the new ones are added. Otherwise the model could answer from outdated instructions.
- **Stable IDs:** indexing the same incident again updates its row instead of adding a copy.

The deletion of old runbook chunks and the stable IDs are already in the code, in [`RunbookService.run`](../src/main/java/com/example/incident/rag/RunbookService.java) and [`PastIncident`](../src/main/java/com/example/incident/rag/PastIncident.java).

## What each step does

| Step | What happens | Component | Code |
| --- | --- | --- | --- |
| **Chunk** | The document is cut at headings. A section over 120 words is split between paragraphs, and one paragraph is repeated in the next chunk. | Plain Java | [`MarkdownChunker.split`](../src/main/java/com/example/incident/rag/MarkdownChunker.java) |
| **Embed and store** | Each chunk becomes 768 numbers that represent its meaning. The text and the numbers are saved in the same row. | `nomic-embed-text`, pgvector | [`RunbookService.run`](../src/main/java/com/example/incident/rag/RunbookService.java) |
| **Retrieve** | The question is embedded with the same model, and the database returns the three closest chunks. | `nomic-embed-text`, pgvector | [`RunbookService.search`](../src/main/java/com/example/incident/rag/RunbookService.java) |
| **Augment** | The text of those chunks is added to the prompt next to the question. | Plain Java | [`RunbookService.answer`](../src/main/java/com/example/incident/rag/RunbookService.java) |
| **Generate** | The chat model writes an answer from that text, or says that the runbook does not cover the question. | `llama3.2` | [`RunbookService.ask`](../src/main/java/com/example/incident/rag/RunbookService.java) |

Vectors are used only to find text. The chat model never sees them. It receives ordinary text.

## One question, step by step

**Question:** How do I go back to the previous version?

**Retrieve.** The right section scores highest, well above a single vector for the whole document:

| Compared with the question | Similarity | Words |
| --- | --- | --- |
| **Deploying and rolling back** | **0.586** | 63 |
| Customer was charged twice | 0.471 | 62 |
| Database connections run out | 0.467 | 111 |
| *Whole runbook as one vector* | *0.431* | *550* |

**Augment.** The prompt carries 236 words of the runbook instead of 550.

**Generate.** The same model gives two very different answers:

| Without the runbook | With the runbook |
| --- | --- |
| Suggests the "History" feature of a text editor | Open the release page, choose the previous version and select Redeploy |

Scores and answers were measured with `nomic-embed-text` and `llama3.2` at temperature 0.

## Settings

| Setting | Value | Effect |
| --- | --- | --- |
| `chunk-max-words` | 120 | Smaller chunks are more precise but carry less context |
| Chunks per question | 3 | More chunks give more context, but also more unrelated text and a slower answer |
| `min-similarity` | 0.55 | Used for past incidents: weaker matches are dropped |
| `dimensions` | 768 | Must match the embedding model. Changing the model means indexing everything again |

## Where it can fail

- **Retrieval fails:** the right chunk is not among the three. The model cannot answer correctly from text it never received.
- **Generation fails:** the right chunk is there, but the model misreads it. Asked how large the connection pool can be, Llama 3.2 answered 200, the database total, instead of 50 per instance.

These are separate problems, so [`RagEvaluation`](../src/main/java/com/example/incident/rag/RagEvaluation.java) scores them separately. The [question set](../src/main/resources/rag/eval-questions.json) gives each question its expected section and a pattern that a correct answer must contain. Three questions have no answer in the runbook, to check that the model says so. A unit test verifies that every expected answer really appears in its section.

Baseline with `nomic-embed-text` and `llama3.2`:

| Measure | Result |
| --- | --- |
| Right section in the top 3 | 17 of 17 |
| Right section came first | 15 of 17 |
| Correct answers | 13 of 17 |
| Said the runbook has no answer, when it has none | 3 of 3 |

The four wrong answers:

| Question | What went wrong |
| --- | --- |
| How large can the connection pool be? | Answered 200, the database total, instead of 50 |
| When should I cancel a release that has just gone out? | Said the runbook does not cover it, although the section came first |
| How many servers should I update at the same time? | Same, with the section in second place |
| The money was taken but the order still shows as unpaid. Where do I look? | Same, with the section in second place |

In three of the four, the model refused although it had the text. The question used different words from the runbook, such as "cancel a release" for "roll back".
