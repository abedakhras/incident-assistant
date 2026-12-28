package com.example.incident.lab;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** מעבדה 4: embeddings. כל משפט הופך לרשימת מספרים, ומשפטים עם משמעות דומה יוצאים קרובים. */
@RestController
class EmbeddingLab {

  private static final List<String> SENTENCES = List.of(
      "The database has no free connections",
      "The customer object is null",
      "The bank API is slow to respond",
      "The recipe needs two eggs and flour");

  record Match(String sentence, double similarity) {}
  record Result(int dimensions, List<Match> matches) {}

  private final EmbeddingModel embeddings;

  EmbeddingLab(EmbeddingModel embeddings) {
    this.embeddings = embeddings;
  }

  @PostMapping(value = "/lab/embeddings", consumes = MediaType.TEXT_PLAIN_VALUE)
  Result compare(@RequestBody String text) {
    float[] query = embeddings.embed(text);
    List<float[]> vectors = embeddings.embed(SENTENCES);
    var matches = IntStream.range(0, SENTENCES.size())
        .mapToObj(i -> new Match(SENTENCES.get(i), cosine(query, vectors.get(i))))
        .sorted(Comparator.comparingDouble(Match::similarity).reversed())
        .toList();
    return new Result(query.length, matches);
  }

  /** דמיון בין שני וקטורים: 1 = אותו כיוון, 0 = אין קשר. */
  static double cosine(float[] a, float[] b) {
    double dot = 0, normA = 0, normB = 0;
    for (int i = 0; i < a.length; i++) {
      dot += a[i] * b[i];
      normA += a[i] * a[i];
      normB += b[i] * b[i];
    }
    return dot / (Math.sqrt(normA) * Math.sqrt(normB));
  }
}
