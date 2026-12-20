package com.reviewbot.review;

import com.reviewbot.service.PrFile;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;

@Component
public class DiffChunker {
    // FileFilter currently caps each patch at 20,000 characters; keep one file's diff intact when possible.
    private static final int MAX_CHARS = 20_000;

    public List<DiffChunk> chunk(List<PrFile> files) {
        List<DiffChunk> chunks = new ArrayList<>();
        if (files == null) return chunks;
        for (PrFile file : files) {
            if (file == null || file.filename() == null || file.patch() == null || file.patch().isBlank()) continue;
            StringBuilder current = new StringBuilder();
            for (String line : file.patch().split("\\R", -1)) {
                int length = line.length() + 1;
                if (!current.isEmpty() && current.length() + length > MAX_CHARS) {
                    chunks.add(new DiffChunk(file.filename(), current.toString()));
                    current.setLength(0);
                }
                current.append(line).append('\n');
            }
            if (!current.isEmpty()) chunks.add(new DiffChunk(file.filename(), current.toString()));
        }
        return chunks;
    }
}
