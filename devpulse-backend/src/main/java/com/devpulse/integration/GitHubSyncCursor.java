package com.devpulse.integration;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Incremental cursor and local knowledge passed into {@link GitHubIntegrationClient}
 * so repeated syncs fetch only new or updated GitHub records and skip redundant detail calls.
 */
public record GitHubSyncCursor(
    Instant commitSince,
    Instant prUpdatedSince,
    Instant issueUpdatedSince,
    Set<String> knownEnrichedCommitShas,
    Set<String> knownCommitShas,
    Set<Integer> knownTerminalEnrichedPrNumbers,
    Map<Integer, Instant> knownPrUpdatedAt
) {
    public static GitHubSyncCursor empty() {
        return new GitHubSyncCursor(null, null, null, Set.of(), Set.of(), Set.of(), Map.of());
    }
}
