package com.example.incident.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownChunkerTest {

  @Test
  void cutsAtHeadingsAndKeepsTheTitleWithEachChunk() {
    var chunks = new MarkdownChunker(50).split("# Runbook\r\n\r\n## Deploy\r\nOne at a time.\r\n\r\n## Rollback\r\nRedeploy.\r\n");
    assertThat(chunks).extracting(MarkdownChunker.Chunk::text)
        .containsExactly("Runbook > Deploy\nOne at a time.", "Runbook > Rollback\nRedeploy.");
  }

  @Test
  void splitsLongSectionsWithOverlap() {
    var chunks = new MarkdownChunker(6).split("# R\n\n## S\na b c\n\nd e f\n\ng h i\n");
    assertThat(chunks).extracting(MarkdownChunker.Chunk::text)
        .containsExactly("R > S\na b c\n\nd e f", "R > S\nd e f\n\ng h i");
  }
}
