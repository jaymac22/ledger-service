package ledger.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ledger.domain.Account;
import ledger.domain.TransferCommand;
import ledger.service.AccountService;
import ledger.service.TransferService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class OutboxKafkaIT extends AbstractIntegrationTest {

    @Autowired
    AccountService accounts;
    @Autowired
    TransferService transfers;
    @Autowired
    ObjectMapper json;
    @Value("${ledger.outbox.topic}")
    String topic;

    @Test
    void completedAndRejectedTransfersArePublishedToKafka() throws Exception {
        Account from = accounts.open("Publisher", "USD");
        Account to = accounts.open("Subscriber", "USD");
        accounts.deposit(from.getId(), 1_000, UUID.randomUUID().toString());

        UUID ok = transfers.transfer(UUID.randomUUID().toString(),
                new TransferCommand(from.getId(), to.getId(), 600, "USD", null)).transfer().getId();
        UUID bounced = transfers.transfer(UUID.randomUUID().toString(),
                new TransferCommand(from.getId(), to.getId(), 600, "USD", null)).transfer().getId();

        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        List<JsonNode> seen = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(250))) {
                    seen.add(json.readTree(record.value()));
                }
                assertThat(seen).anySatisfy(e -> {
                    assertThat(e.get("transferId").asText()).isEqualTo(ok.toString());
                    assertThat(e.get("eventType").asText()).isEqualTo("TransferCompleted");
                });
                assertThat(seen).anySatisfy(e -> {
                    assertThat(e.get("transferId").asText()).isEqualTo(bounced.toString());
                    assertThat(e.get("eventType").asText()).isEqualTo("TransferRejected");
                    assertThat(e.get("failureReason").asText()).isEqualTo("INSUFFICIENT_FUNDS");
                });
            });
        }
    }
}
