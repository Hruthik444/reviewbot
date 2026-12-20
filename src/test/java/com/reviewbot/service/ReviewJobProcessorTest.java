package com.reviewbot.service;

import com.reviewbot.entities.ReviewJob;
import com.reviewbot.repository.PullRequestFileRepository;
import com.reviewbot.repository.ReviewJobRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewJobProcessorTest {

    @Mock
    private GitHubClient gitHubClient;

    @Mock
    private FileFilter fileFilter;

    @Mock
    private PullRequestFileRepository pullRequestFileRepository;

    @Mock
    private ReviewJobRepository reviewJobRepository;

    @Mock
    private com.reviewbot.review.ReviewService reviewService;

    @InjectMocks
    private ReviewJobProcessor reviewJobProcessor;

    @Test
    void processAsyncRunsAiReviewAfterSavingFetchedFiles() throws Exception {
        ReviewJob job = new ReviewJob();
        job.setDeliveryId("delivery-success");
        job.setRepoFullName("owner/repository");
        job.setPrNumber(8);
        job.setInstallationId(123L);

        List<PrFile> files = List.of(new PrFile("src/App.java", "modified", 1, 0,
                "@@ -1,1 +1,2 @@\\n old\\n+new line"));
        when(gitHubClient.getInstallationToken(123L)).thenReturn("installation-token");
        when(gitHubClient.listPullRequestFiles("owner", "repository", 8, "installation-token"))
                .thenReturn(files);
        when(fileFilter.filter(files)).thenReturn(files);
        when(reviewService.review(files)).thenReturn(
                new com.reviewbot.review.ReviewResult("Looks good.", java.util.List.of()));

        reviewJobProcessor.processAsync(job);

        assertEquals("FETCHED", job.getStatus());
        verify(pullRequestFileRepository).saveAll(org.mockito.ArgumentMatchers.anyList());
        verify(reviewService).review(files);
        verify(reviewJobRepository, org.mockito.Mockito.times(2)).save(job);
    }

    @Test
    void processAsyncMarksJobFailedWhenGitHubClientThrows() throws Exception {
        ReviewJob job = new ReviewJob();
        job.setDeliveryId("delivery-123");
        job.setRepoFullName("owner/repository");
        job.setPrNumber(7);
        job.setInstallationId(123L);

        when(gitHubClient.getInstallationToken(123L))
                .thenThrow(new RuntimeException("GitHub authentication failed"));

        reviewJobProcessor.processAsync(job);

        ArgumentCaptor<ReviewJob> jobCaptor = ArgumentCaptor.forClass(ReviewJob.class);
        verify(reviewJobRepository, org.mockito.Mockito.times(2)).save(jobCaptor.capture());

        ReviewJob savedJob = jobCaptor.getValue();
        assertEquals("FAILED", savedJob.getStatus());
        assertEquals(1, savedJob.getAttempts());
        assertEquals("GitHub authentication failed", savedJob.getError());
    }
}