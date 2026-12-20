package com.reviewbot.review;

import org.springframework.stereotype.Component;

@Component
public class PromptBuilder {
    public String systemPrompt() {
        return "You are a senior software engineer reviewing a GitHub pull request.\n"
                + "Find only actionable bugs, security vulnerabilities, performance problems, and clear maintainability defects.\n"
                + "Do not report style preferences. Review only added or modified lines and use exact file paths and new-file line numbers from the diff.\n"
                + "Do not invent surrounding code. Return an empty findings array when there is nothing important to report.\n"
                + "Return ONLY valid JSON with this shape: {\"summary\":\"2-4 sentence overview\",\"findings\":[{\"file\":\"path\",\"line\":42,\"severity\":\"critical|warning|suggestion\",\"message\":\"concrete problem and impact\",\"suggestion\":\"optional fix\"}]}.\n"
                + "Do not use Markdown fences or text outside the JSON.";
    }

    public String userPrompt(String filename, String patch) {
        return "Review this pull request diff. File: " + filename
                + "\nReturn findings only for added or modified lines in this file.\n\n<diff>\n"
                + patch + "\n</diff>";
    }
}
