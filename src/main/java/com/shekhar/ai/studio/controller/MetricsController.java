package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.dto.ApiResponse;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Measurement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

@RestController
@RequestMapping("/api/v1/metrics")
@RequiredArgsConstructor
public class MetricsController {

    private final MeterRegistry meterRegistry;

    @GetMapping
    public ResponseEntity<ApiResponse<MetricsSnapshot>> getMetrics() {
        List<MetricSnapshot> metrics = meterRegistry.getMeters().stream()
                .filter(meter -> isRelevantMetric(meter.getId().getName()))
                .map(MetricsController::toSnapshot)
                .sorted(Comparator.comparing(MetricSnapshot::name)
                        .thenComparing(metric -> metric.tags().toString()))
                .toList();

        MetricsSnapshot snapshot = new MetricsSnapshot(LocalDateTime.now(), metrics);
        return ResponseEntity.ok(ApiResponse.<MetricsSnapshot>builder()
                .success(true)
                .data(snapshot)
                .timestamp(LocalDateTime.now())
                .build());
    }

    private static boolean isRelevantMetric(String name) {
        return name.startsWith("gen_ai.")
                || name.startsWith("spring.ai.")
                || name.equals("http.server.requests")
                || name.startsWith("jvm.memory.")
                || name.startsWith("process.")
                || name.startsWith("system.");
    }

    private static MetricSnapshot toSnapshot(Meter meter) {
        Map<String, String> tags = meter.getId().getTags().stream()
                .collect(Collectors.toMap(Tag::getKey, Tag::getValue, (first, second) -> second, LinkedHashMap::new));
        List<MeasurementSnapshot> measurements = StreamSupport.stream(meter.measure().spliterator(), false)
                .filter(measurement -> Double.isFinite(measurement.getValue()))
                .map(MetricsController::toSnapshot)
                .toList();
        return new MetricSnapshot(
                meter.getId().getName(),
                meter.getId().getDescription(),
                tags,
                measurements
        );
    }

    private static MeasurementSnapshot toSnapshot(Measurement measurement) {
        return new MeasurementSnapshot(measurement.getStatistic().name(), measurement.getValue());
    }

    public record MetricsSnapshot(LocalDateTime collectedAt, List<MetricSnapshot> metrics) {
    }

    public record MetricSnapshot(
            String name,
            String description,
            Map<String, String> tags,
            List<MeasurementSnapshot> measurements
    ) {
    }

    public record MeasurementSnapshot(String statistic, double value) {
    }
}
