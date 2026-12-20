
package com.reviewbot.service;

import com.reviewbot.entities.ReviewJob;
import com.reviewbot.entities.PullRequestFile;
import com.reviewbot.repository.PullRequestFileRepository;
import com.reviewbot.repository.ReviewJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Async;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

@Service
public class ReviewJobProcessor {

    private final GitHubClient gitHubClient;
    private final FileFilter fileFilter;
    private final PullRequestFileRepository pullRequestFileRepository;
    private final ReviewJobRepository reviewJobRepository;
    private final com.reviewbot.review.ReviewService reviewService;

    private static final Logger log =
            LoggerFactory.getLogger(ReviewJobProcessor.class);

    public ReviewJobProcessor(
            GitHubClient gitHubClient,
            FileFilter fileFilter,
            PullRequestFileRepository pullRequestFileRepository,
            ReviewJobRepository reviewJobRepository,
            com.reviewbot.review.ReviewService reviewService
    ) {
        this.gitHubClient = gitHubClient;
        this.fileFilter = fileFilter;
        this.pullRequestFileRepository = pullRequestFileRepository;
        this.reviewJobRepository = reviewJobRepository;
        this.reviewService = reviewService;
    }

    public List<PrFile> process(ReviewJob job) throws Exception {

        if (job.getInstallationId() == null) {
            throw new IllegalStateException(
                    "Installation ID is missing for review job: " + job.getId()
            );
        }

        String[] repositoryParts = job.getRepoFullName().split("/", 2);

        if (repositoryParts.length != 2) {
            throw new IllegalArgumentException("Invalid repository name");
        }

        String owner = repositoryParts[0];
        String repo = repositoryParts[1];

        String token = gitHubClient.getInstallationToken(
                job.getInstallationId()
        );

        List<PrFile> changedFiles = gitHubClient.listPullRequestFiles(
                owner,
                repo,
                job.getPrNumber(),
                token
        );

        return fileFilter.filter(changedFiles);
    }

    @Async
    public void processAsync(ReviewJob job) {
        try {
            job.setStatus("PROCESSING");
            job.setAttempts(job.getAttempts() + 1);
            job.setError(null);
            reviewJobRepository.save(job);

            List<PrFile> files = process(job);

            List<PullRequestFile> entities = files.stream()
                    .map(file -> {
                        PullRequestFile entity = new PullRequestFile();

                        entity.setReviewJob(job);
                        entity.setFilename(file.filename());
                        entity.setFileStatus(file.status());
                        entity.setAdditions(file.additions());
                        entity.setDeletions(file.deletions());
                        entity.setPatch(file.patch());

                        return entity;
                    })
                    .toList();

            pullRequestFileRepository.saveAll(entities);

            // Analyze the fetched PR diffs with the configured API/Ollama LLM.
            com.reviewbot.review.ReviewResult reviewResult = reviewService.review(files);
            log.info("AI review completed for job {}: {} finding(s). Summary: {}",
                    job.getId(), reviewResult.findings().size(), reviewResult.summary());

            job.setStatus("FETCHED");
            job.setError(null);
            reviewJobRepository.save(job);

            log.info(
                    "Fetched, filtered and saved {} files for review job {}",
                    entities.size(),
                    job.getId()
            );

        } catch (Exception e) {
            job.setStatus("FAILED");
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.isBlank()) {
                errorMessage = e.getClass().getSimpleName();
            }
            job.setError(errorMessage.length() > 1000
                    ? errorMessage.substring(0, 1000)
                    : errorMessage);
            try {
                reviewJobRepository.save(job);
            } catch (Exception saveException) {
                log.error("Failed to save FAILED status for review job {}", job.getId(), saveException);
            }
            log.error(
                    "Failed to process review job {}",
                    job.getId(),
                    e
            );
        }
    }
}
