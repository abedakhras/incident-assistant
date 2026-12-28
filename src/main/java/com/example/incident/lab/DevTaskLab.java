package com.example.incident.lab;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/** מעבדה 2: ספריית פרומפטים לפיתוח. התשובה מגיעה ב-streaming, מילה אחרי מילה. */
@RestController
class DevTaskLab {

  enum Task {
    UNIT_TESTS("""
        Write JUnit 5 tests for the code.
        Cover one normal case, one edge case and one failure case.
        Test only behaviour that exists in the code. Return only Java code."""),
    SECURITY("""
        Review the code for security problems.
        For each problem give: the line, the risk, and the fixed code.
        If you find none, say so. Do not invent problems."""),
    SQL("""
        Review the SQL for correctness and performance.
        Give an improved query, and an index if one would help. Explain each change in one sentence."""),
    DEVOPS("""
        Write a Dockerfile for the application described.
        Use a multi-stage build and a non-root user. Do not put secrets in the image.""");

    final String prompt;

    Task(String prompt) { this.prompt = prompt; }
  }

  private final ChatClient chat;

  DevTaskLab(ChatClient.Builder builder) {
    this.chat = builder.build();
  }

  @PostMapping(value = "/lab/dev", consumes = MediaType.TEXT_PLAIN_VALUE, produces = "text/plain;charset=UTF-8")
  Flux<String> run(@RequestParam Task task, @RequestBody String input) {
    return chat.prompt()
        .system("You are a senior engineer.\n" + task.prompt)
        .user(u -> u.text("<input>\n{input}\n</input>").param("input", input))
        .stream()   // במקום call(): לא מחכים לתשובה המלאה
        .content();
  }
}
