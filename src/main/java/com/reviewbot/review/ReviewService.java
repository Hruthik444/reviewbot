package com.reviewbot.review;

import com.reviewbot.llm.LlmClient;
import com.reviewbot.service.PrFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReviewService {
    private static final Logger log = LoggerFactory.getLogger(ReviewService.class);
    private final LlmClient llmClient;
    private final DiffChunker diffChunker;
    private final PromptBuilder promptBuilder;
    private final FindingValidator findingValidator;

    public ReviewService(LlmClient llmClient, DiffChunker diffChunker, PromptBuilder promptBuilder, FindingValidator findingValidator) {
        this.llmClient = llmClient;
        this.diffChunker = diffChunker;
        this.promptBuilder = promptBuilder;
        this.findingValidator = findingValidator;
    }

    public ReviewResult review(List<PrFile> files) {
        List<DiffChunk> chunks = diffChunker.chunk(files);
        if (chunks.isEmpty()) return new ReviewResult("No reviewable code changes were found.", List.of());
        List<String> summaries = new ArrayList<>();
        Map<String, ReviewFinding> uniqueFindings = new LinkedHashMap<>();
        for (DiffChunk chunk : chunks) {
            String response = llmClient.complete(promptBuilder.systemPrompt(), promptBuilder.userPrompt(chunk.filename(), chunk.patch()));
            ReviewResult result = findingValidator.parseAndValidate(response, files);
            if (!result.summary().isBlank()) summaries.add(result.summary());
            for (ReviewFinding finding : result.findings()) {
                String key = finding.file() + ":" + finding.line() + ":" + finding.message();
                uniqueFindings.putIfAbsent(key, finding);
            }
            log.debug("Reviewed diff chunk for {}: {} accepted findings", chunk.filename(), result.findings().size());
        }
        String summary = summaries.isEmpty() ? "Review completed. No actionable issues were identified." : String.join(" ", summaries);
        return new ReviewResult(summary, List.copyOf(uniqueFindings.values()));
    }
}
