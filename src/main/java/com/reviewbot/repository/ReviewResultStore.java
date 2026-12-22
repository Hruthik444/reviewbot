package com.reviewbot.repository;

import com.reviewbot.review.ReviewResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ReviewResultStore {

    // JdbcTemplate writes review details directly to the PostgreSQL tables.
    private final JdbcTemplate jdbc;

    public ReviewResultStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void save(Long jobId, ReviewResult result) {
        // Save the overall AI summary under the review job's unique ID.
        jdbc.update("INSERT INTO review_result(job_id, summary) VALUES (?, ?)", jobId, result.summary());

        // A clean review has a summary but no individual findings to insert.
        if (result.findings().isEmpty())
            return;

        // Insert findings in batches rather than issuing a separate query for each one.
        jdbc.batchUpdate("""
                INSERT INTO review_finding(job_id, filename, line_number, severity, message, suggestion)
                VALUES (?, ?, ?, ?, ?, ?)
                """, result.findings(), 100, (ps, finding) -> {
            // Match the placeholders in the SQL INSERT with each finding's fields.
            ps.setLong(1, jobId);
            ps.setString(2, finding.file());
            ps.setInt(3, finding.line());
            ps.setString(4, finding.severity());
            ps.setString(5, finding.message());
            ps.setString(6, finding.suggestion());
        });
    }
}