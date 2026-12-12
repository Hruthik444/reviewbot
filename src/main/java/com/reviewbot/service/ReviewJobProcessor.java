
package com.reviewbot.service;

import com.reviewbot.domain.ReviewJob;
import com.reviewbot.domain.PullRequestFile;
import com.reviewbot.repository.PullRequestFileRepository;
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

    private static final Logger log =
            LoggerFactory.getLogger(ReviewJobProcessor.class);

    public ReviewJobProcessor(
            GitHubClient gitHubClient,
            FileFilter fileFilter,
            PullRequestFileRepository pullRequestFileRepository
    ) {
        this.gitHubClient = gitHubClient;
        this.fileFilter = fileFilter;
        this.pullRequestFileRepository = pullRequestFileRepository;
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

            log.info(
                    "Fetched, filtered and saved {} files for review job {}",
                    entities.size(),
                    job.getId()
            );

        } catch (Exception e) {
            log.error(
                    "Failed to process review job {}",
                    job.getId(),
                    e
            );
        }
    }
}
