package com.example.incident.lab;

import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** מעבדה 3: tool calling. המודל מבקש להפעיל מתודת Java, ו-Spring AI מפעיל אותה ומחזיר לו את התוצאה. */
@RestController
class ToolLab {

  record Answer(String answer, List<String> toolCalls) {}

  private final ChatClient chat;

  ToolLab(ChatClient.Builder builder) {
    this.chat = builder.defaultSystem("""
        You investigate production incidents.
        Use the tools to get facts about a service. Answer in 2 or 3 sentences, only from the tool results.
        """).build();
  }

  @PostMapping(value = "/lab/tools", consumes = MediaType.TEXT_PLAIN_VALUE)
  Answer ask(@RequestBody String question) {
    var tools = new IncidentTools();
    String answer = chat.prompt().user(u -> u.text("{q}").param("q", question)).tools(tools).call().content();
    return new Answer(answer, tools.calls);
  }
}
