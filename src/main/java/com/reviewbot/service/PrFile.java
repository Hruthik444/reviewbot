package com.reviewbot.service;

public record PrFile(
        String filename,
        String status,
        int additions,
        int deletions,
        String patch
) {}