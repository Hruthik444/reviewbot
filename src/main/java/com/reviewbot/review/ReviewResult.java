package com.reviewbot.review;

import java.util.List;

public record ReviewResult(String summary, List<ReviewFinding> findings) {
    public ReviewResult {
        summary = summary == null ? "" : summary;
        findings = findings == null ? List.of() : List.copyOf(findings);
    }
}
