package com.interview.simulator.admin.quality.dto;

public record QualityScanResult(int scanned, int easy, int suspicious, long durationMs) {
}
