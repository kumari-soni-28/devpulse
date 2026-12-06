package com.devpulse.dto.response;

import java.util.List;

public record CodeIssueDetailResponse(
    CodeIssueResponse issue,
    List<ActivityLogResponse> resolutionHistory
) {
}
