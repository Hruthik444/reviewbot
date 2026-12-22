package com.reviewbot.service;

import com.reviewbot.entities.ReviewJob;
import com.reviewbot.entities.PullRequestFile;
import com.reviewbot.repository.PullRequestFileRepository;
import com.reviewbot.repository.ReviewJobRepository;
import com.reviewbot.repository.ReviewResultStore;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Async;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

@Service
public class ReviewJobProcessor {

    // Collaborators handle GitHub access, filtering, persistence, AI analysis and publishing.
    private final GitHubClient gitHubClient;
    private final ReviewResultStore results;
    private final ReviewPublisher publisher;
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
            com.reviewbot.review.ReviewService reviewService,
            ReviewResultStore results,
            ReviewPublisher publisher
    ) {
        this.gitHubClient = gitHubClient;
        this.fileFilter = fileFilter;
        this.pullRequestFileRepository = pullRequestFileRepository;
        this.reviewJobRepository = reviewJobRepository;
        this.reviewService = reviewService;
        this.results = results;
        this.publisher = publisher;
    }

    public List<PrFile> process(ReviewJob job) throws Exception {

        // GitHub App installation identifies which repository permissions to use.
        if (job.getInstallationId() == null) {
            throw new IllegalStateException(
                    "Installation ID is missing for review job: " + job.getId()
            );
        }

        // Split "owner/repository" into the two API path parameters.
        String[] repositoryParts = job.getRepoFullName().split("/", 2);

        if (repositoryParts.length != 2) {
            throw new IllegalArgumentException("Invalid repository name");
        }

        String owner = repositoryParts[0];
        String repo = repositoryParts[1];

        // Use a short-lived installation token rather than a personal access token.
        String token = gitHubClient.getInstallationToken(
                job.getInstallationId()
        );

        // Fetch every changed file from the pull request.
        List<PrFile> changedFiles = gitHubClient.listPullRequestFiles(
                owner,
                repo,
                job.getPrNumber(),
                token
        );

        // Keep only supported files with manageable text patches for AI review.
        return fileFilter.filter(changedFiles);
    }

    @Async
    public void processAsync(ReviewJob job) {
        try {
            // Record that processing has started and count this attempt.
            job.setStatus("PROCESSING");
            job.setAttempts(job.getAttempts() + 1);
            job.setError(null);
            reviewJobRepository.save(job);

            // Retrieve the reviewable changes from GitHub.
            List<PrFile> files = process(job);

            // Convert GitHub file records into database entities linked to this job.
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

            // Preserve the fetched patches for later inspection and debugging.
            pullRequestFileRepository.saveAll(entities);

            // Analyze the fetched PR diffs with the configured API/Ollama LLM.
            com.reviewbot.review.ReviewResult reviewResult = reviewService.review(files);

            // Save the AI summary and line-specific findings before posting to GitHub.
            results.save(job.getId(), reviewResult);

            // Keep publishing failures distinguishable from review-generation failures.
            job.setStatus("PUBLISHING");
            reviewJobRepository.save(job);

            // Submit one review with its findings to the matching PR commit.
            publisher.publish(job, reviewResult, gitHubClient.getInstallationToken(job.getInstallationId()));

            // Only mark the job published after GitHub accepts the review.
            job.setStatus("PUBLISHED");
            job.setError(null);
            reviewJobRepository.save(job);

            log.info(
                    "Fetched, filtered and saved {} files for review job {}",
                    entities.size(),
                    job.getId()
            );

        } catch (Exception e) {
            // Preserve the interruption signal if the running worker was interrupted.
            if (e instanceof InterruptedException)
                Thread.currentThread().interrupt();

            // A failure during publishing is shown separately from earlier failures.
            job.setStatus("PUBLISHING".equals(job.getStatus()) ? "PUBLISH_FAILED" : "FAILED");

            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.isBlank()) {
                errorMessage = e.getClass().getSimpleName();
            }

            // Limit stored error messages to a reasonable size.
            job.setError(errorMessage.length() > 1000
                    ? errorMessage.substring(0, 1000)
                    : errorMessage);

            // Even if saving the failure state fails, still log the original error.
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
