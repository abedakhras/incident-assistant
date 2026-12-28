package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

/** Checks the RAG rules with a mocked store and model, so no database is needed. */
class RagServiceTest {

  private final VectorStore store = mock(VectorStore.class);
  private final ChatModel model = mock(ChatModel.class);
  private RagService service;

  @BeforeEach
  void setUp() {
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    service = new RagService(store, ChatClient.builder(model), 3, 0.55);
  }

  private void found(String... ids) {
    when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(ids).stream()
        .map(id -> Document.builder().text("Fix for " + id)
            .metadata(Map.of("incidentId", id, "service", "payment-service")).score(0.7).build())
        .toList());
  }

  private void modelAnswers(String json) {
    when(model.call(any(Prompt.class)))
        .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
  }

  @Test
  void addsRetrievedIncidentsToThePrompt() {
    found("INC-101");
    modelAnswers("{\"rootCause\":\"small pool\",\"suggestedFix\":\"raise it\",\"sourceIds\":[\"INC-101\"]}");

    var result = service.diagnose("timeout {\"id\": 7}");

    var sent = ArgumentCaptor.forClass(Prompt.class);
    verify(model).call(sent.capture());
    assertThat(sent.getValue().getContents()).contains("[INC-101]", "Fix for INC-101", "timeout {\"id\": 7}");
    assertThat(result.diagnosis().sourceIds()).containsExactly("INC-101");
  }

  @Test
  void dropsCitationsThatWereNotRetrieved() {
    found("INC-101");
    modelAnswers("{\"rootCause\":\"x\",\"suggestedFix\":\"y\",\"sourceIds\":[\"INC-101\",\"INC-999\"]}");
    assertThat(service.diagnose("error").diagnosis().sourceIds()).containsExactly("INC-101");
  }

  @Test
  void unknownNeverCarriesAFix() {
    found("INC-101");
    modelAnswers("{\"rootCause\":\"Unknown\",\"suggestedFix\":\"restart\",\"sourceIds\":[\"INC-101\"]}");
    var diagnosis = service.diagnose("error").diagnosis();
    assertThat(diagnosis.suggestedFix()).isEmpty();
    assertThat(diagnosis.sourceIds()).isEmpty();
  }

  @Test
  void doesNotCallTheModelWhenNothingIsSimilar() {
    found();
    assertThat(service.diagnose("two eggs and flour").diagnosis().rootCause()).isEqualTo("unknown");
    verify(model, never()).call(any(Prompt.class));
  }
}
