package com.reviewbot.service;

import com.reviewbot.entities.ReviewJob;
import com.reviewbot.review.*;
import java.io.IOException;
import java.net.http.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewPublisherTest {

    // Check that reviews are posted once and stale commit reviews are rejected.
    @Test
    @SuppressWarnings("unchecked")
    void postsOneReviewAndRejectsStaleCommits() throws Exception {
        // Mock GitHub HTTP calls so tests never reach the network.
        var http = mock(HttpClient.class);
        HttpResponse<String> head = mock(HttpResponse.class);
        HttpResponse<Void> post = mock(HttpResponse.class);

        when(head.statusCode()).thenReturn(200);
        when(head.body()).thenReturn("{\"head\":{\"sha\":\"abc\"}}");
        when(post.statusCode()).thenReturn(200);

        // Fake GET, POST and a second GET in the order the publisher performs them.
        doReturn(head, post, head).when(http).send(any(), any());

        var publisher = new ReviewPublisher(new ObjectMapper(), http);
        var job = new ReviewJob();
        job.setRepoFullName("owner/repo");
        job.setPrNumber(8);
        job.setHeadSha("abc");

        var result = new ReviewResult("Check this", List.of(
                new ReviewFinding("App.java", 2, "warning", "Missing check", null)));
        publisher.publish(job, result, "test");

        // Simulate the pull request having a different head commit.
        job.setHeadSha("old");
        assertThrows(IOException.class, () -> publisher.publish(job, result, "test"));

        // Capture requests to verify GitHub's review endpoint receives a POST.
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(3)).send(requests.capture(), any());

        var review = requests.getAllValues().get(1);
        assertEquals("POST", review.method());
        assertEquals("https://api.github.com/repos/owner/repo/pulls/8/reviews", review.uri().toString());
    }
}