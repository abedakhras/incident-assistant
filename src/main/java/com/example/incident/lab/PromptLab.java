package com.example.incident.lab;

import com.example.incident.lab.Ticket.Category;
import com.openai.errors.OpenAIException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Compares three prompt strategies on the same labelled tickets, by accuracy and time. */
@RestController
class PromptLab {

  enum Strategy { ZERO_SHOT, FEW_SHOT, CHAIN_OF_THOUGHT }

  record Direct(Category category) {}

  // Field order matters: tokens are generated in sequence, so the analysis
  // can only influence the category if it is written first.
  record Reasoned(String analysis, Category category) {}

  record Row(String ticket, Category expected, String actual, boolean correct, String analysis) {}
  record Report(Strategy strategy, String prompt, int correct, int total, long millis, List<Row> rows) {}

  private static final String TASK = """
      Classify the production error into exactly one category:
      DATABASE, NETWORK, CODE_BUG or CONFIGURATION.
      """;

  // Kept separate from the test set so the answers do not leak into the prompt.
  private static final String EXAMPLES = """

      Examples:
      "Duplicate entry '7' for key 'PRIMARY'" -> DATABASE
      "No route to host: inventory.internal" -> NETWORK
      "NullPointerException at UserService.java:18" -> CODE_BUG
      "Invalid value 'abc' for property server.port" -> CONFIGURATION
      """;

  private static final String THINK = """

      First write a short analysis: which part of the system failed, and what the evidence is.
      Then choose the category that matches your analysis.
      """;

  private final ChatClient chat;

  PromptLab(ChatClient.Builder builder) {
    this.chat = builder.defaultAdvisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT).build();
  }

  @PostMapping("/lab/prompts")
  Report run(@RequestParam Strategy strategy) {
    String system = switch (strategy) {
      case ZERO_SHOT -> TASK;
      case FEW_SHOT -> TASK + EXAMPLES;
      case CHAIN_OF_THOUGHT -> TASK + THINK;
    };
    long start = System.nanoTime();
    List<Row> rows = new ArrayList<>();
    for (Ticket ticket : Ticket.TEST_SET) {
      rows.add(classify(strategy, system, ticket));
    }
    int correct = (int) rows.stream().filter(Row::correct).count();
    return new Report(strategy, system, correct, rows.size(), (System.nanoTime() - start) / 1_000_000, rows);
  }

  private Row classify(Strategy strategy, String system, Ticket ticket) {
    var call = chat.prompt().system(system)
        .user(u -> u.text("<error>\n{error}\n</error>").param("error", ticket.text()))
        .call();
    try {
      Reasoned answer = strategy == Strategy.CHAIN_OF_THOUGHT
          ? call.entity(Reasoned.class)
          : new Reasoned("", call.entity(Direct.class).category());
      return new Row(ticket.text(), ticket.expected(), String.valueOf(answer.category()),
          answer.category() == ticket.expected(), answer.analysis());
    } catch (OpenAIException e) {
      throw e; // Provider failure (no connection, bad key), not a wrong answer: fail the run.
    } catch (RuntimeException e) {
      // Unparseable output counts as a wrong answer instead of aborting the run.
      return new Row(ticket.text(), ticket.expected(), "ERROR: " + e.getClass().getSimpleName(), false, "");
    }
  }
}
