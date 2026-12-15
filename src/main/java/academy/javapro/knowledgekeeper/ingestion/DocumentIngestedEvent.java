package academy.javapro.knowledgekeeper.ingestion;

/** Published after a file is (re-)ingested; the curator reacts to it asynchronously. */
public record DocumentIngestedEvent(String path, String contentHash, String text) {}
