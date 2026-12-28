package com.example.incident.rag;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/** Indexes a long runbook in chunks and compares chunk search with embedding the whole document. */
@Service
@Profile("rag")
class RunbookService implements ApplicationRunner {

  record ChunkMatch(String section, double similarity, int words, String text) {}

  record Comparison(double wholeDocumentSimilarity, int wholeDocumentWords, int totalChunks, List<ChunkMatch> chunks) {}

  private static final Logger log = LoggerFactory.getLogger(RunbookService.class);
  private static final String ONLY_RUNBOOKS = "type == 'runbook'";

  private final VectorStore store;
  private final EmbeddingModel embeddings;
  private final String runbook;
  private final List<MarkdownChunker.Chunk> chunks;

  RunbookService(VectorStore store, EmbeddingModel embeddings,
                 @Value("classpath:rag/payment-service-runbook.md") Resource file,
                 @Value("${rag.chunk-max-words}") int maxWords) throws java.io.IOException {
    this.store = store;
    this.embeddings = embeddings;
    this.runbook = file.getContentAsString(StandardCharsets.UTF_8);
    this.chunks = new MarkdownChunker(maxWords).split(runbook);
  }

  @Override
  public void run(ApplicationArguments args) {
    List<Document> documents = new ArrayList<>();
    for (int i = 0; i < chunks.size(); i++) {
      String id = UUID.nameUUIDFromBytes(("payment-service-runbook#" + i).getBytes(StandardCharsets.UTF_8)).toString();
      documents.add(new Document(id, chunks.get(i).text(),
          Map.of("type", "runbook", "service", "payment-service", "section", chunks.get(i).section())));
    }
    // Chunk boundaries move when the text or the size changes, so old chunks are removed first.
    store.delete(ONLY_RUNBOOKS);
    store.add(documents);
    log.info("Indexed the runbook as {} chunks", documents.size());
  }

  Comparison compare(String question) {
    double whole = cosine(embeddings.embed(question), embeddings.embed(runbook));
    var matches = store.similaritySearch(SearchRequest.builder()
            .query(question).topK(3).filterExpression(ONLY_RUNBOOKS).build())
        .stream().map(d -> new ChunkMatch(String.valueOf(d.getMetadata().get("section")),
            d.getScore() == null ? 0 : d.getScore(), MarkdownChunker.words(d.getText()), d.getText())).toList();
    return new Comparison(whole, MarkdownChunker.words(runbook), chunks.size(), matches);
  }

  private static double cosine(float[] a, float[] b) {
    double dot = 0, normA = 0, normB = 0;
    for (int i = 0; i < a.length; i++) {
      dot += a[i] * b[i];
      normA += a[i] * a[i];
      normB += b[i] * b[i];
    }
    return dot / (Math.sqrt(normA) * Math.sqrt(normB));
  }
}
