package ru.aibuyer.mvp.analytics;

import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class AnalyticsWorker {
    private final AnalyticsService service;
    AnalyticsWorker(AnalyticsService service) { this.service=service; }

    @Scheduled(initialDelayString="${app.analytics.initial-delay-ms:1000}",fixedDelayString="${app.analytics.poll-ms:1000}")
    public void poll() {
        var today=AnalyticsService.today();
        for (long company:service.due(today)) service.enqueueIfDue(company,today);
        for (var job:service.pending()) {
            try {
                service.markRunning(job);
                service.calculate(job);
            } catch (RuntimeException ex) {
                LoggerFactory.getLogger(getClass()).error("Calculation {} failed",job.id(),ex);
                service.failed(job,ex instanceof ArithmeticException ? "NUMERIC_OVERFLOW":"INTERNAL_ERROR");
            }
        }
    }
}
