
package com.reviewbot.webhook;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class SignatureVerifierTest {

    private static final String SECRET = "my-local-test-secret";

    private final SignatureVerifier verifier =
            new SignatureVerifier(SECRET);

    @Test
    void shouldAcceptValidSignature() throws Exception {

        byte[] payload = """
                {"action":"opened","number":10}
                """.getBytes(StandardCharsets.UTF_8);

        String signature = generateSignature(payload);

        boolean result = verifier.isValid(payload, signature);

        assertTrue(result);
    }

    @Test
    void shouldRejectInvalidSignature() {

        byte[] payload = """
                {"action":"opened","number":10}
                """.getBytes(StandardCharsets.UTF_8);

        String invalidSignature = "sha256=invalidsignature";

        boolean result = verifier.isValid(payload, invalidSignature);

        assertFalse(result);
    }

    private String generateSignature(byte[] payload) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        SecretKeySpec key = new SecretKeySpec(
                SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );

        mac.init(key);

        byte[] hash = mac.doFinal(payload);

        return "sha256=" + HexFormat.of().formatHex(hash);
    }
}
