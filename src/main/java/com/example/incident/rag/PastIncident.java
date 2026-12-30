package com.example.incident.rag;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.springframework.ai.document.Document;

/** A resolved incident. The text is what gets embedded and later shown to the model. */
record PastIncident(String id, String service, String problem, String cause, String fix) {

  Document toDocument() {
    String text = "Problem: " + problem + "\nCause: " + cause + "\nFix: " + fix;
    // A stable ID makes indexing repeatable: a restart updates the row instead of adding a copy.
    String rowId = UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
    return SearchableText.document(rowId, text, Map.of("type", "incident", "incidentId", id, "service", service));
  }
}
