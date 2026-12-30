package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.ClassPathResource;

class RunbookServiceTest {

  private final HybridSearch hybrid = mock(HybridSearch.class);
  private final ChatModel model = mock(ChatModel.class);
  private RunbookService service;

  @BeforeEach
  void setUp() throws Exception {
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.call(any(Prompt.class)))
        .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("Redeploy.")))));
    service = new RunbookService(mock(VectorStore.class), hybrid, mock(EmbeddingModel.class), ChatClient.builder(model),
        new ClassPathResource("rag/payment-service-runbook.md"), 120);
  }

  @Test
  void sendsOnlyTheRetrievedChunksToTheModel() {
    var document = Document.builder()
        .text("Select Redeploy").metadata(Map.of("section", "Rolling back")).score(0.6).build();
    when(hybrid.search(anyString(), anyString(), anyInt(), any()))
        .thenReturn(List.of(new HybridSearch.Hit(document, 1, 0, 0.01)));

    var answer = service.answer("How do I roll back?");

    var sent = ArgumentCaptor.forClass(Prompt.class);
    verify(model).call(sent.capture());
    assertThat(sent.getValue().getContents()).contains("Select Redeploy", "How do I roll back?")
        .doesNotContain("idempotency key");
    assertThat(answer.answer()).isEqualTo("Redeploy.");
  }

  @Test
  void answersWithoutSearchingWhenTheRunbookIsOff() {
    assertThat(service.answerWithoutRunbook("How do I roll back?").chunks()).isEmpty();
    verifyNoInteractions(hybrid);
  }
}
