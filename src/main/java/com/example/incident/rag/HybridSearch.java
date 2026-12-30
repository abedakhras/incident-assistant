package com.example.incident.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Runs two searches, by meaning and by exact words, and merges the two ranked lists. Reranking is optional. */
@Component
@Profile("rag")
class HybridSearch {

  enum Mode { MEANING, WORDS, HYBRID, RERANKED }

  /** Ranks start at 1. Zero means that this search did not find the document. */
  record Hit(Document document, int meaningRank, int wordsRank, double score) {}

  private static final int CANDIDATES = 10;
  /** The usual constant for reciprocal rank fusion. It keeps one first place from deciding everything. */
  private static final int RRF_K = 60;
  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:[-_.][\\p{L}\\p{N}]+)*");

  private final VectorStore store;
  private final JdbcTemplate jdbc;
  private final JsonMapper json;
  private final Reranker reranker;
  private final String table;

  HybridSearch(VectorStore store, JdbcTemplate jdbc, JsonMapper json, Reranker reranker,
               @Value("${spring.ai.vectorstore.pgvector.table-name}") String table) {
    this.store = store;
    this.jdbc = jdbc;
    this.json = json;
    this.reranker = reranker;
    this.table = table;
    // The vector store has created the table by now. This index makes the word search fast.
    jdbc.execute("CREATE INDEX IF NOT EXISTS " + table + "_words ON " + table
        + " USING gin (to_tsvector('english', content))");
  }

  List<Hit> search(String query, String type, int topK, Mode mode) {
    List<Document> byMeaning = mode == Mode.WORDS ? List.of() : byMeaning(query, type);
    List<Document> byWords = mode == Mode.MEANING ? List.of() : byWords(query, type);
    List<Hit> merged = fuse(byMeaning, byWords);
    if (mode == Mode.RERANKED) {
      List<Hit> candidates = merged.stream().limit(CANDIDATES).toList();
      merged = reranker.order(query, candidates.stream().map(hit -> hit.document().getText()).toList())
          .stream().map(candidates::get).toList();
    }
    return merged.stream().limit(topK).toList();
  }

  /** Finds text with a similar meaning, even when no word is the same. */
  private List<Document> byMeaning(String query, String type) {
    return store.similaritySearch(SearchRequest.builder()
        .query(query).topK(CANDIDATES).filterExpression("type == '" + type + "'").build());
  }

  /** Finds text that contains the words themselves, such as an error code. No AI model is involved. */
  private List<Document> byWords(String query, String type) {
    String words = toTsQuery(query);
    if (words.isEmpty()) {
      return List.of();
    }
    return jdbc.query("SELECT id, content, metadata FROM " + table
            + ", to_tsquery('english', ?) q WHERE metadata->>'type' = ? AND to_tsvector('english', content) @@ q"
            + " ORDER BY ts_rank(to_tsvector('english', content), q) DESC, id LIMIT " + CANDIDATES,
        (row, i) -> new Document(row.getString("id"), row.getString("content"),
            json.readValue(row.getString("metadata"), new TypeReference<Map<String, Object>>() {})),
        words, type);
  }

  /** Any word may match. Quotes keep a code such as PAY-1001 together as one phrase. */
  static String toTsQuery(String query) {
    return WORD.matcher(query).results().map(m -> "'" + m.group() + "'").distinct()
        .reduce((a, b) -> a + " | " + b).orElse("");
  }

  /**
   * Reciprocal rank fusion: each list adds 1 / (60 + rank). It uses only positions,
   * because a cosine similarity and a word score are not on the same scale.
   */
  static List<Hit> fuse(List<Document> byMeaning, List<Document> byWords) {
    Map<String, Hit> hits = new LinkedHashMap<>();
    for (int i = 0; i < byMeaning.size(); i++) {
      hits.put(byMeaning.get(i).getId(), new Hit(byMeaning.get(i), i + 1, 0, 1.0 / (RRF_K + i + 1)));
    }
    for (int i = 0; i < byWords.size(); i++) {
      int rank = i + 1;
      Document document = byWords.get(i);
      hits.merge(document.getId(), new Hit(document, 0, rank, 1.0 / (RRF_K + rank)),
          (a, b) -> new Hit(a.document(), a.meaningRank(), rank, a.score() + b.score()));
    }
    List<Hit> merged = new ArrayList<>(hits.values());
    merged.sort(Comparator.comparingDouble(Hit::score).reversed());
    return merged;
  }
}
