
package com.reviewbot.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class FileFilter {

    private static final Set<String> IGNORED_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".gif", ".svg",
            ".ico", ".pdf", ".zip", ".jar", ".class"
    );

    private static final Set<String> IGNORED_FILES = Set.of(
            "package-lock.json",
            "yarn.lock",
            "pnpm-lock.yaml",
            "gradle.lockfile"
    );

    public List<PrFile> filter(List<PrFile> files) {

        return files.stream()
                .filter(file -> file.patch() != null && !file.patch().isBlank())
                .filter(file -> !file.status().equals("removed"))
                .filter(file -> !shouldIgnore(file.filename()))
                .filter(file -> file.patch().length() <= 20_000)
                .toList();
    }

    private boolean shouldIgnore(String filename) {

        String lower = filename.toLowerCase();

        if (IGNORED_FILES.contains(lower.substring(lower.lastIndexOf('/') + 1))) {
            return true;
        }

        if (lower.contains("/node_modules/")
                || lower.startsWith("node_modules/")
                || lower.contains("/dist/")
                || lower.startsWith("dist/")
                || lower.contains("/build/")
                || lower.startsWith("build/")) {
            return true;
        }

        if (lower.endsWith(".min.js")) {
            return true;
        }

        return IGNORED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }
}
