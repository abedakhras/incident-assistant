package com.example.incident.rag;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Reorders search results with a cross-encoder: a small model that reads the question and one text together
 * and returns a relevance score. It runs in this process and is downloaded once, on first use.
 */
@Component
@Profile("rag")
class Reranker {

  private static final Logger log = LoggerFactory.getLogger(Reranker.class);
  /** A fixed revision and checksums, so the model cannot change without a code change. */
  private static final String MODEL = "https://huggingface.co/cross-encoder/ms-marco-MiniLM-L6-v2/resolve/"
      + "233902d25c440f23af6f7d6e94d2946bac0bee0a/";
  private static final String MODEL_SHA256 = "c80a8b34256ea453093d612e3ac48d3d965a0c0a48c7906709af8b8e28461bf9";
  private static final String TOKENIZER_SHA256 = "d241a60d5e8f04cc1b2b3e9ef7a4921b27bf526d9f6050ab90f9267a1f9e5c66";

  private final Path directory;
  private HuggingFaceTokenizer tokenizer;
  private OrtSession session;

  Reranker(@Value("${rag.reranker-directory}") String directory) {
    this.directory = Path.of(directory);
  }

  /** Returns the positions of the texts, most relevant first. */
  List<Integer> order(String question, List<String> texts) {
    return byScore(texts.stream().map(text -> score(question, text)).toList());
  }

  static List<Integer> byScore(List<Float> scores) {
    return IntStream.range(0, scores.size()).boxed()
        .sorted(Comparator.comparing((Integer i) -> scores.get(i)).reversed()).toList();
  }

  private float score(String question, String text) {
    load();
    Encoding tokens = tokenizer.encode(question, text);
    OrtEnvironment env = OrtEnvironment.getEnvironment();
    try (OnnxTensor ids = OnnxTensor.createTensor(env, new long[][] {tokens.getIds()});
         OnnxTensor mask = OnnxTensor.createTensor(env, new long[][] {tokens.getAttentionMask()});
         OnnxTensor types = OnnxTensor.createTensor(env, new long[][] {tokens.getTypeIds()});
         OrtSession.Result result = session.run(
             Map.of("input_ids", ids, "attention_mask", mask, "token_type_ids", types))) {
      return ((float[][]) result.get(0).getValue())[0][0];
    } catch (OrtException e) {
      throw new IllegalStateException("The reranking model failed", e);
    }
  }

  private synchronized void load() {
    if (session != null) {
      return;
    }
    try {
      Path vocabulary = fetch("tokenizer.json", TOKENIZER_SHA256);
      Path model = fetch("onnx/model_quint8_avx2.onnx", MODEL_SHA256);
      tokenizer = HuggingFaceTokenizer.newInstance(vocabulary, Map.of("truncation", "true", "maxLength", "512"));
      session = OrtEnvironment.getEnvironment().createSession(model.toString());
    } catch (IOException | OrtException e) {
      throw new IllegalStateException("Could not load the reranking model", e);
    }
  }

  private Path fetch(String name, String sha256) throws IOException {
    Path file = directory.resolve(Path.of(name).getFileName());
    if (Files.exists(file) && sha256.equals(sha256(file))) {
      return file;
    }
    log.info("Downloading {} to {}", name, directory);
    Files.createDirectories(directory);
    Path partial = Files.createTempFile(directory, "download", null);
    try {
      try (var in = URI.create(MODEL + name).toURL().openStream()) {
        Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
      }
      if (!sha256.equals(sha256(partial))) {
        throw new IOException("Wrong checksum for " + name);
      }
      return Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(partial);
    }
  }

  private static String sha256(Path file) throws IOException {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @PreDestroy
  synchronized void close() throws OrtException {
    if (session != null) {
      session.close();
      tokenizer.close();
    }
  }
}
