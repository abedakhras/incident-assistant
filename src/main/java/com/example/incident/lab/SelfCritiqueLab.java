package com.example.incident.lab;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Draft, review and revise a customer message in three separate model calls. */
@RestController
class SelfCritiqueLab {

  record Result(String draft, String critique, String improved) {}

  private static final String RULES = """
      Rules for a customer message:
      1. At most 2 sentences.
      2. No technical words, such as pool, timeout, exception or service names.
      3. Say what the customer cannot do now.
      4. Do not promise a time.
      """;

  private final ChatClient chat;

  SelfCritiqueLab(ChatClient.Builder builder) {
    this.chat = builder.build();
  }

  @PostMapping(value = "/lab/critique", consumes = MediaType.TEXT_PLAIN_VALUE)
  Result run(@RequestBody String incident) {
    String draft = ask("Write a message to customers about this incident. Return only the message.",
        "<incident>\n" + incident + "\n</incident>");

    // Explicit rules give a checkable review; a generic "improve this" does not.
    String critique = ask("You are a strict reviewer. Check the message against each rule. "
            + "For each rule write PASS or FAIL and a short reason. Do not rewrite the message.\n" + RULES,
        "<message>\n" + draft + "\n</message>");

    // Calls are stateless, so the draft and the review are sent again.
    String improved = ask("Rewrite the message so that it follows every rule. Return only the new message.\n" + RULES,
        "<message>\n" + draft + "\n</message>\n<review>\n" + critique + "\n</review>");

    return new Result(draft, critique, improved);
  }

  private String ask(String system, String user) {
    return chat.prompt().system(system).user(u -> u.text("{text}").param("text", user)).call().content();
  }
}
