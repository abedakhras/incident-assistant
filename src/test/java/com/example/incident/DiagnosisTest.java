package com.example.incident;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Exercises the full request path against a fake OpenAI-compatible server. No key or cost. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DiagnosisTest {

  static HttpServer fake;
  static volatile String sentToModel;
  @Value("${local.server.port}") int port;

  @DynamicPropertySource
  static void fakeModel(DynamicPropertyRegistry registry) throws Exception {
    fake = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    fake.createContext("/v1/chat/completions", exchange -> {
      sentToModel = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      byte[] body = """
          {"id":"1","object":"chat.completion","created":1,"model":"fake-model",
           "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant",
           "content":"{\\"rootCause\\":\\"customer is null\\",\\"severity\\":\\"HIGH\\",\\"suggestedFix\\":\\"check for null\\",\\"nextChecks\\":[\\"check the order\\"]}"}}],
           "usage":{"prompt_tokens":120,"completion_tokens":30,"total_tokens":150}}
          """.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    fake.start();
    registry.add("spring.ai.openai.base-url", () -> "http://localhost:" + fake.getAddress().getPort() + "/v1");
    registry.add("spring.ai.openai.api-key", () -> "test");
  }

  @AfterAll
  static void stop() { fake.stop(0); }

  HttpResponse<String> post(String log, String temperature) throws Exception {
    return HttpClient.newHttpClient().send(HttpRequest.newBuilder(
            URI.create("http://localhost:" + port + "/diagnose?temperature=" + temperature))
        .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString(log)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void returnsStructuredDiagnosis() throws Exception {
    // The braces check that JSON inside a log does not break the prompt template.
    var response = post("NullPointerException {\"orderId\": 7}", "0.7");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"rootCause\":\"customer is null\"", "\"severity\":\"HIGH\"",
        "\"inputTokens\":120", "\"outputTokens\":30");
    assertThat(sentToModel).contains("0.7", "gpt-5.4-mini", "orderId", "Do not guess");
  }

  @Test
  void rejectsBadInput() throws Exception {
    assertThat(post("   ", "0").statusCode()).isEqualTo(400);
    assertThat(post("error", "5").statusCode()).isEqualTo(400);
  }
}
