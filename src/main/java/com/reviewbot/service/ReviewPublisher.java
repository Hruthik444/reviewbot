package com.reviewbot.service;

import com.reviewbot.entities.ReviewJob;
import com.reviewbot.review.ReviewFinding;
import com.reviewbot.review.ReviewResult;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

@Service
public class ReviewPublisher {

    // JSON serializer and HTTP client used for GitHub API requests.
    private final ObjectMapper mapper;
    private final HttpClient http;

    @org.springframework.beans.factory.annotation.Autowired
    public ReviewPublisher(ObjectMapper mapper) {
        // Use a bounded connection timeout for real network requests.
        this(mapper, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    ReviewPublisher(ObjectMapper mapper, HttpClient http) {
        // This constructor also lets tests supply a mock HTTP client.
        this.mapper = mapper;
        this.http = http;
    }

    private String comment(ReviewFinding finding) {
        // Combine the finding's severity, problem description and optional fix.
        String body = finding.severity() + " — " + finding.message();
        if (finding.suggestion() != null)
            body += "\n\nSuggestion\n\n" + finding.suggestion();

        return plain(body);
    }

    // Indent model output as literal text to prevent mentions and embedded Markdown.
    private String plain(String text) {
        return text.lines()
                .map(line -> "    " + line)
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    public void publish(ReviewJob job, ReviewResult result, String token) throws IOException, InterruptedException {
        // Address the exact GitHub pull request associated with this review job.
        String url = "https://api.github.com/repos/" + job.getRepoFullName() + "/pulls/" + job.getPrNumber();

        // Authorize requests with this GitHub App installation's access token.
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token);

        // Read the latest PR head commit before publishing any potentially outdated comments.
        var current = http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
        if (current.statusCode() != 200)
            throw new IOException("GitHub PR lookup failed: HTTP " + current.statusCode());

        // Stop if someone pushed new commits after the AI reviewed the original diff.
        if (!job.getHeadSha().equals(mapper.readTree(current.body()).path("head").path("sha").asString(""))) {
            throw new IOException("PR changed during review. Skipped outdated comments.");
        }

        // GitHub's RIGHT side refers to line numbers in the updated file.
        var comments = result.findings().stream()
                .map(f -> Map.of(
                        "path", f.file(),
                        "line", f.line(),
                        "side", "RIGHT",
                        "body", comment(f)))
                .toList();

        // One review contains both the overall summary and all inline comments.
        var payload = Map.of("commit_id", job.getHeadSha(), "event", "COMMENT",
                "body", "### ReviewBot\n\n" + plain(result.summary()), "comments", comments);

        // POST the prepared JSON review to GitHub.
        var post = request.uri(URI.create(url + "/reviews"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
        var response = http.send(post, HttpResponse.BodyHandlers.discarding());

        // Surface unsuccessful responses so the job can record a publishing failure.
        if (response.statusCode() != 200 && response.statusCode() != 201) {
            throw new IOException("GitHub review submission failed: HTTP " + response.statusCode());
        }
    }
}