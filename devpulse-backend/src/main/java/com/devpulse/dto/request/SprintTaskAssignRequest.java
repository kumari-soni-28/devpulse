package com.devpulse.dto.request;

import java.util.List;

public record SprintTaskAssignRequest(
    List<Long> taskIds,
    List<Long> issueIds
) {
}
