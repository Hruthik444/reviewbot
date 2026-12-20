package com.reviewbot.review;

public record ReviewFinding(String file, int line, String severity, String message, String suggestion) {}
