package com.reviewbot.review;

import com.reviewbot.service.PrFile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class FindingValidator {
    private static final Pattern HUNK_HEADER = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,(\\d+))? @@.*$");
    private static final Set<String> SEVERITIES = Set.of("critical", "warning", "suggestion");
    private final ObjectMapper objectMapper;

    public FindingValidator(ObjectMapper objectMapper) { this.objectMapper = objectMapper; }

    public ReviewResult parseAndValidate(String rawJson, List<PrFile> sourceFiles) {
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(rawJson));
            if (root == null || !root.isObject()) throw new IllegalArgumentException("LLM response must be a JSON object");
            List<ReviewFinding> findings = new ArrayList<>();
            JsonNode items = root.path("findings");
            if (items.isArray()) {
                for (JsonNode item : items) {
                    ReviewFinding finding = validateFinding(item, sourceFiles);
                    if (finding != null) findings.add(finding);
                }
            }
            return new ReviewResult(text(root, "summary"), findings);
        } catch (Exception e) {
            throw new IllegalArgumentException("Unable to parse structured LLM review response: " + e.getMessage(), e);
        }
    }

    private ReviewFinding validateFinding(JsonNode item, List<PrFile> sourceFiles) {
        if (item == null || !item.isObject()) return null;
        String filename = text(item, "file");
        String message = text(item, "message");
        String severity = text(item, "severity").toLowerCase(Locale.ROOT);
        JsonNode lineNode = item.path("line");
        if (filename.isBlank() || message.isBlank() || !lineNode.isIntegralNumber() || !SEVERITIES.contains(severity)) return null;
        int line = lineNode.asInt();
        if (line <= 0) return null;
        PrFile matchingFile = sourceFiles.stream().filter(file -> file != null && filename.equals(file.filename())).findFirst().orElse(null);
        if (matchingFile == null || !addedLines(matchingFile.patch()).contains(line)) return null;
        String suggestion = text(item, "suggestion");
        return new ReviewFinding(filename, line, severity, message, suggestion.isBlank() ? null : suggestion);
    }

    private Set<Integer> addedLines(String patch) {
        Set<Integer> lines = new HashSet<>();
        if (patch == null) return lines;
        int newLine = -1;
        for (String diffLine : patch.split("\\R")) {
            Matcher matcher = HUNK_HEADER.matcher(diffLine);
            if (matcher.matches()) { newLine = Integer.parseInt(matcher.group(1)); continue; }
            if (newLine < 0 || diffLine.isEmpty()) continue;
            char marker = diffLine.charAt(0);
            if (marker == '+') {
                if (!diffLine.startsWith("+++")) lines.add(newLine);
                newLine++;
            } else if (marker == ' ') {
                newLine++;
            }
        }
        return lines;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? "" : value.asString("").trim();
    }

    private String stripCodeFence(String value) {
        if (value == null) throw new IllegalArgumentException("LLM response is null");
        String trimmed = value.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) return trimmed.substring(firstNewline + 1, lastFence).trim();
        }
        return trimmed;
    }
}
