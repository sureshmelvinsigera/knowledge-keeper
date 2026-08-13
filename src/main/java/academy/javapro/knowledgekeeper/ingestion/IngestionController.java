package academy.javapro.knowledgekeeper.ingestion;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Small ops window into ingestion: what's in the store, and a manual
 * "scan now" trigger so demos don't have to wait for the schedule.
 */
@RestController
@RequestMapping("/api/v1/ingestion")
class IngestionController {

    private final IngestedFileRepository repository;
    private final VaultScanner scanner;

    IngestionController(IngestedFileRepository repository, VaultScanner scanner) {
        this.repository = repository;
        this.scanner = scanner;
    }

    @GetMapping("/files")
    List<IngestedFileRepository.IngestedFile> files() {
        return repository.findAll();
    }

    @PostMapping("/scan")
    Map<String, String> scanNow() {
        scanner.scan();
        return Map.of("status", "scan complete");
    }
}