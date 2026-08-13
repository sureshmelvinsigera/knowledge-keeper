package academy.javapro.knowledgekeeper.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.stream.Stream;

/**
 * Polls the vault folder on a schedule and hands new/changed files to ingestion.
 *
 * Why polling instead of filesystem events (WatchService)? Deliberate:
 * cloud-sync clients (Proton Drive included) write temp files, rename, and
 * touch files in bursts — event streams get noisy and platform-quirky.
 * A periodic scan + content hashing is boring, portable, and self-healing:
 * if a scan is missed, the next one catches everything. Boring wins.
 */
@Component
public class VaultScanner {

    private static final Logger log = LoggerFactory.getLogger(VaultScanner.class);

    private final IngestionProperties properties;
    private final IngestedFileRepository repository;
    private final IngestionService ingestionService;

    public VaultScanner(IngestionProperties properties,
                        IngestedFileRepository repository,
                        IngestionService ingestionService) {
        this.properties = properties;
        this.repository = repository;
        this.ingestionService = ingestionService;
    }

    /** Runs on startup and then every keeper.ingestion.scan-interval. */
    @Scheduled(initialDelay = 3000, fixedDelayString = "${keeper.ingestion.scan-interval:PT30S}")
    public void scan() {
        Path vault = Path.of(properties.vaultPath()).toAbsolutePath().normalize();
        if (!Files.isDirectory(vault)) {
            log.warn("Vault folder {} does not exist — nothing to scan", vault);
            return;
        }

        try (Stream<Path> files = Files.walk(vault)) {
            files.filter(Files::isRegularFile)
                    .filter(this::isSupported)
                    .forEach(file -> checkAndIngest(vault, file));
        } catch (IOException e) {
            log.error("Vault scan failed", e);
        }
    }

    private void checkAndIngest(Path vault, Path file) {
        String relativePath = vault.relativize(file).toString();
        try {
            String hash = sha256(file);
            boolean unchanged = repository.findHash(relativePath)
                    .map(hash::equals)
                    .orElse(false);
            if (unchanged) {
                return; // seen this exact content before — skip, no re-embedding
            }
            ingestionService.ingest(file, relativePath, hash);
        } catch (Exception e) {
            // One bad file must never kill the scan for the rest of the vault.
            log.error("Failed to ingest {}", relativePath, e);
        }
    }

    private boolean isSupported(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        int dot = name.lastIndexOf('.');
        return dot > 0 && IngestionProperties.SUPPORTED_EXTENSIONS.contains(name.substring(dot + 1));
    }

    private String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file)));
    }
}