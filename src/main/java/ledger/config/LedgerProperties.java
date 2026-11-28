package ledger.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "ledger")
public record LedgerProperties(Outbox outbox, Cors cors) {

    public record Outbox(String topic, int batchSize, long pollIntervalMs) {
    }

    public record Cors(List<String> allowedOrigins) {
    }
}
