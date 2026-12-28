package com.example.incident.lab;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs one prompt twice with the given sampling settings to show how repeatable the output is.
 * Intended for the local profile: some OpenAI models reject some of these settings.
 */
@RestController
class SettingsLab {

  record Run(String text, String finishReason, Integer outputTokens) {}

  private final ChatClient chat;

  SettingsLab(ChatClient.Builder builder) {
    this.chat = builder.build();
  }

  @PostMapping(value = "/lab/settings", consumes = MediaType.TEXT_PLAIN_VALUE)
  List<Run> run(@RequestBody String prompt,
                @RequestParam double temperature,
                @RequestParam double topP,
                @RequestParam double frequencyPenalty,
                @RequestParam double presencePenalty,
                @RequestParam int maxTokens) {
    List<Run> runs = new ArrayList<>();
    for (int i = 0; i < 2; i++) {
      var response = chat.prompt()
          .user(u -> u.text("{p}").param("p", prompt))
          .options(ChatOptions.builder()
              .temperature(temperature)
              .topP(topP)
              .frequencyPenalty(frequencyPenalty)
              .presencePenalty(presencePenalty)
              .maxTokens(maxTokens))
          .call()
          .chatResponse();
      var result = response.getResult();
      runs.add(new Run(result.getOutput().getText(), result.getMetadata().getFinishReason(),
          response.getMetadata().getUsage().getCompletionTokens()));
    }
    return runs;
  }
}
