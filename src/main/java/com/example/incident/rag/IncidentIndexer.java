package com.example.incident.rag;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Indexing: embeds every past incident and stores its text and vector in PostgreSQL. */
@Component
@Profile("rag")
class IncidentIndexer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(IncidentIndexer.class);

  private final VectorStore store;
  private final JsonMapper json;
  private final Resource incidents;

  IncidentIndexer(VectorStore store, JsonMapper json,
                  @Value("classpath:rag/past-incidents.json") Resource incidents) {
    this.store = store;
    this.json = json;
    this.incidents = incidents;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    List<PastIncident> all;
    try (var in = incidents.getInputStream()) {
      all = json.readValue(in, new TypeReference<List<PastIncident>>() {});
    }
    // add() calls the embedding model for each document, then writes the rows.
    store.add(all.stream().map(PastIncident::toDocument).toList());
    log.info("Indexed {} past incidents", all.size());
  }
}
