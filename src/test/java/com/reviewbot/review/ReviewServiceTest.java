package com.reviewbot.review;

import com.reviewbot.service.PrFile;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewServiceTest {
    @Test
    void sendsDiffToLlmAndReturnsValidatedReview() {
        com.reviewbot.llm.LlmClient llm = mock(com.reviewbot.llm.LlmClient.class);
        when(llm.complete(anyString(), anyString())).thenReturn(
                "{\"summary\":\"One possible issue.\",\"findings\":["
                + "{\"file\":\"A.java\",\"line\":3,\"severity\":\"warning\",\"message\":\"Null risk\",\"suggestion\":\"Guard it\"}]}");
        ReviewService service = new ReviewService(llm, new DiffChunker(), new PromptBuilder(),
                new FindingValidator(new tools.jackson.databind.ObjectMapper()));
        PrFile file = new PrFile("A.java", "modified", 1, 0, "@@ -2,1 +2,2 @@\n old\n+new code");
        ReviewResult result = service.review(List.of(file));
        assertEquals("One possible issue.", result.summary());
        assertEquals(1, result.findings().size());
        verify(llm, times(1)).complete(anyString(), contains("A.java"));
    }
}
