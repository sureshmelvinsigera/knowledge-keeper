package academy.javapro.knowledgekeeper.ingestion;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Set;

/**
 * Typed view of the keeper.ingestion.* block in application.yml.
 * A record + @ConfigurationProperties beats @Value scattered around:
 * one place, validated at startup, refactor-safe.
 */
@ConfigurationProperties(prefix = "keeper.ingestion")
public record IngestionProperties(String vaultPath) {

    /** File types we know how to parse (Tika handles all of them). */
    public static final Set<String> SUPPORTED_EXTENSIONS =
            Set.of("md", "txt", "pdf", "docx", "html");
}