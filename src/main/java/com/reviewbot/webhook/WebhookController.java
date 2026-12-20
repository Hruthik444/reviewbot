
package com.reviewbot.webhook;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.reviewbot.entities.ReviewJob;
import com.reviewbot.repository.ReviewJobRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.reviewbot.service.ReviewJobProcessor;

@RestController
@RequestMapping("/api/webhooks")
public class WebhookController {

    private final SignatureVerifier signatureVerifier;
    private final ReviewJobRepository reviewJobRepository;
    private final ObjectMapper objectMapper;
    private final ReviewJobProcessor reviewJobProcessor;

    public WebhookController(
            SignatureVerifier signatureVerifier,
            ReviewJobRepository reviewJobRepository,
            ObjectMapper objectMapper,
            ReviewJobProcessor reviewJobProcessor) {

        this.signatureVerifier = signatureVerifier;
        this.reviewJobRepository = reviewJobRepository;
        this.objectMapper = objectMapper;
        this.reviewJobProcessor = reviewJobProcessor;
    }

    @PostMapping("/github")
    public ResponseEntity<String> receiveWebhook(
            @RequestBody byte[] payload,
            @RequestHeader(value = "X-Hub-Signature-256", required = false)
            String signature,
            @RequestHeader(value = "X-GitHub-Event", required = false)
            String event,
            @RequestHeader(value = "X-GitHub-Delivery", required = false)
            String deliveryId) {

        // 1. Verify webhook signature
        if (!signatureVerifier.isValid(payload, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Invalid webhook signature");
        }

        // 2. Validate required headers
        if (event == null || deliveryId == null || deliveryId.isBlank()) {
            return ResponseEntity.badRequest()
                    .body("Missing required GitHub headers");
        }

        // 3. Ignore events other than pull_request
        if (!"pull_request".equals(event)) {
            return ResponseEntity.ok("Event ignored");
        }

        try {
            // 4. Parse the verified JSON payload
            JsonNode root = objectMapper.readTree(payload);

            String action = root.path("action").asText();

            if (!action.equals("opened")
                    && !action.equals("synchronize")
                    && !action.equals("reopened")) {
                return ResponseEntity.ok("Pull request action ignored");
            }

            // 5. Ignore duplicate deliveries
            if (reviewJobRepository.existsByDeliveryId(deliveryId)) {
                return ResponseEntity.ok("Duplicate delivery ignored");
            }

            // 6. Extract pull request details
            JsonNode pullRequest = root.path("pull_request");

            String repoFullName =
                    root.path("repository").path("full_name").asText();

            int prNumber = pullRequest.path("number").asInt();

            String headSha =
                    pullRequest.path("head").path("sha").asText();

            JsonNode installation = root.path("installation");

            Long installationId = installation.hasNonNull("id")
                    ? installation.path("id").asLong()
                    : null;

            // 7. Validate extracted details
            if (repoFullName.isBlank()
                    || prNumber <= 0
                    || headSha.isBlank()) {
                return ResponseEntity.badRequest()
                        .body("Invalid pull request payload");
            }

            // 8. Create PENDING review job
            ReviewJob job = new ReviewJob();
            job.setDeliveryId(deliveryId);
            job.setRepoFullName(repoFullName);
            job.setPrNumber(prNumber);
            job.setHeadSha(headSha);
            job.setInstallationId(installationId);

            reviewJobRepository.saveAndFlush(job);
            reviewJobProcessor.processAsync(job);

            return ResponseEntity.ok("Review job created");

        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.ok("Duplicate delivery ignored");

        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body("Unable to process webhook payload");
        }
    }
}
