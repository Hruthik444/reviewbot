package com.reviewbot.review;

import com.reviewbot.service.PrFile;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FindingValidatorTest {
    private final FindingValidator validator = new FindingValidator(new ObjectMapper());
    private final PrFile file = new PrFile("src/UserService.java", "modified", 1, 0,
            "@@ -10,2 +10,3 @@\n context line\n+String name = user.getName();\n another context line");

    @Test
    void acceptsFindingOnAddedLine() {
        String json = "{\"summary\":\"Potential null issue\",\"findings\":[{\"file\":\"src/UserService.java\",\"line\":11,\"severity\":\"warning\",\"message\":\"Possible null dereference\",\"suggestion\":\"Check user first\"}]}";
        ReviewResult result = validator.parseAndValidate(json, List.of(file));
        assertEquals(1, result.findings().size());
        assertEquals(11, result.findings().getFirst().line());
    }

    @Test
    void rejectsFindingOnUnchangedLineOrUnknownFile() {
        String json = "{\"summary\":\"Review\",\"findings\":["
                + "{\"file\":\"src/UserService.java\",\"line\":10,\"severity\":\"warning\",\"message\":\"Context line\"},"
                + "{\"file\":\"src/Other.java\",\"line\":11,\"severity\":\"critical\",\"message\":\"Unknown file\"}]}";
        ReviewResult result = validator.parseAndValidate(json, List.of(file));
        assertTrue(result.findings().isEmpty());
    }

    @Test
    void rejectsMalformedJson() {
        assertThrows(IllegalArgumentException.class, () -> validator.parseAndValidate("not json", List.of(file)));
    }
}
