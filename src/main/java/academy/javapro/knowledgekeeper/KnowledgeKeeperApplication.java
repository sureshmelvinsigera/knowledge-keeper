package academy.javapro.knowledgekeeper;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableScheduling              // activates @Scheduled — without this, VaultScanner never runs
@EnableAsync                   // lets the curator run off the ingestion thread
@ConfigurationPropertiesScan   // activates @ConfigurationProperties records like IngestionProperties
public class KnowledgeKeeperApplication {

    public static void main(String[] args) {
        SpringApplication.run(KnowledgeKeeperApplication.class, args);
    }
}