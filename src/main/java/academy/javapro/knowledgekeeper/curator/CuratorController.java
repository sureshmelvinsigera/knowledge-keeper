package academy.javapro.knowledgekeeper.curator;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The curated library: one entry per document with summary, tags and related documents. */
@RestController
@RequestMapping("/api/v1/curator")
class CuratorController {

    private final CuratedDocumentRepository repository;

    CuratorController(CuratedDocumentRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/documents")
    List<CuratedDocumentRepository.CuratedDocument> documents() {
        return repository.findAll();
    }
}
