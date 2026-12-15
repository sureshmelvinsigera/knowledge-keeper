package academy.javapro.knowledgekeeper.documents;

import academy.javapro.knowledgekeeper.ingestion.IngestionProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Serves the text of a vault file so citations in the UI are clickable.
 * Text formats only; the path is resolved against the vault root and must
 * stay inside it (no ../ escapes).
 */
@RestController
@RequestMapping("/api/v1/documents")
class DocumentController {

    private static final Set<String> TEXT_EXTENSIONS = Set.of("md", "txt", "html");

    private final Path vault;

    DocumentController(IngestionProperties properties) {
        this.vault = Path.of(properties.vaultPath()).toAbsolutePath().normalize();
    }

    @GetMapping
    ResponseEntity<String> read(@RequestParam("path") String path) throws IOException {
        Path file = vault.resolve(path).normalize();
        if (!file.startsWith(vault) || !Files.isRegularFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such document");
        }
        String name = file.getFileName().toString().toLowerCase();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || !TEXT_EXTENSIONS.contains(name.substring(dot + 1))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "preview supports md, txt, html");
        }
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .body(Files.readString(file));
    }
}
