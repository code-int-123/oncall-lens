package io.oncalllens.metrics;

import io.oncalllens.metrics.MetricsModels.Anomaly;
import io.oncalllens.metrics.MetricsModels.Sample;
import io.oncalllens.metrics.MetricsModels.Series;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Simple baseline-versus-incident comparison. Scores are heuristic and never treated as proof.
 */
public final class AnomalyDetector {
    private AnomalyDetector() {}

    public static List<Anomaly> detect(List<Series> series, Instant incidentAt) {
        List<Anomaly> anomalies = new ArrayList<>();
        if (series == null) {
            return anomalies;
        }
        Instant split = incidentAt == null ? Instant.now() : incidentAt;
        for (Series item : series) {
            List<Sample> samples = item.samples() == null ? List.of() : item.samples();
            List<Double> baseline = new ArrayList<>();
            List<Sample> incident = new ArrayList<>();
            for (Sample sample : samples) {
                if (sample == null || !Double.isFinite(sample.value())) {
                    continue;
                }
                if (sample.at() != null && sample.at().isBefore(split)) {
                    baseline.add(sample.value());
                } else {
                    incident.add(sample);
                }
            }
            if (baseline.size() < 2 || incident.isEmpty()) {
                continue;
            }
            double mean = mean(baseline);
            double std = stddev(baseline, mean);
            Sample peak = incident.getFirst();
            for (Sample sample : incident) {
                double deviation = Math.abs(sample.value() - mean);
                double peakDeviation = Math.abs(peak.value() - mean);
                if (deviation > peakDeviation || (deviation == peakDeviation && earlier(sample, peak))) {
                    peak = sample;
                }
            }
            double denom = std < 1e-9 ? Math.max(Math.abs(mean) * 0.1, 1e-6) : std;
            double score = Math.abs(peak.value() - mean) / denom;
            // A drop ratio means nothing against a zero baseline: a flat-zero series would always match it.
            boolean zeroBaseline = Math.abs(mean) < 1e-9;
            double ratio = zeroBaseline ? Math.abs(peak.value()) : Math.abs(peak.value() / mean);
            if (score >= 2.0 || ratio >= 1.8 || (!zeroBaseline && ratio <= 0.55)) {
                anomalies.add(new Anomaly(
                        item.name(),
                        peak.at(),
                        round(peak.value()),
                        round(mean),
                        round(score),
                        "Value moved away from the pre-incident baseline. This is a heuristic flag, not a confirmed cause."
                ));
            }
        }
        return anomalies;
    }

    private static boolean earlier(Sample sample, Sample peak) {
        if (sample.at() == null) {
            return false;
        }
        return peak.at() == null || sample.at().isBefore(peak.at());
    }

    private static double mean(List<Double> values) {
        double sum = 0;
        for (double value : values) {
            sum += value;
        }
        return values.isEmpty() ? 0 : sum / values.size();
    }

    private static double stddev(List<Double> values, double mean) {
        if (values.size() < 2) {
            return 0;
        }
        double sum = 0;
        for (double value : values) {
            double d = value - mean;
            sum += d * d;
        }
        return Math.sqrt(sum / (values.size() - 1));
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
