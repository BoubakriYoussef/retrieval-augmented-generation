package com.safemeal.ragpoc.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import jakarta.annotation.PostConstruct;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Component
public class RagDataLoader {

    private static final Logger log = LoggerFactory.getLogger(RagDataLoader.class);

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final ResourceLoader resourceLoader;
    private final String pdfPath;
    private final int chunkSize;
    private final int chunkOverlap;
    private final boolean pdfEnabled;

    public RagDataLoader(
            EmbeddingModel embeddingModel,
            EmbeddingStore<TextSegment> embeddingStore,
            ResourceLoader resourceLoader,
            @Value("${rag.pdf-path}") String pdfPath,
            @Value("${rag.chunk-size:900}") int chunkSize,
            @Value("${rag.chunk-overlap:150}") int chunkOverlap,
            @Value("${rag.pdf-enabled:true}") boolean pdfEnabled
    ) {
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.resourceLoader = resourceLoader;
        this.pdfPath = pdfPath;
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
        this.pdfEnabled = pdfEnabled;
    }

    @PostConstruct
    public void loadData() {
        if (!pdfEnabled) {
            log.info("PDF loader desactive (rag.pdf-enabled=false).");
            return;
        }
        Resource resource = resourceLoader.getResource(pdfPath);
        if (!resource.exists()) {
            log.warn("PDF introuvable: {}. Ajoute un fichier ou change rag.pdf-path.", pdfPath);
            return;
        }

        String text = extractPdfText(resource);
        if (text.isBlank()) {
            log.warn("PDF sans texte exploitable: {}", pdfPath);
            return;
        }

        List<String> chunks = chunkText(text, chunkSize, chunkOverlap);
        List<TextSegment> segments = chunks.stream()
                .map(TextSegment::from)
                .toList();

        Response<List<Embedding>> response = embeddingModel.embedAll(segments);
        List<Embedding> embeddings = response.content();
        for (int i = 0; i < segments.size(); i++) {
            embeddingStore.add(embeddings.get(i), segments.get(i));
        }
        int dimension = embeddings.isEmpty() ? 0 : embeddings.get(0).dimension();
        log.info("PDF indexe: {} segments, dimension embedding={}", segments.size(), dimension);

        int maxLogged = 20;
        int toLog = Math.min(maxLogged, segments.size());
        for (int i = 0; i < toLog; i++) {
            int chunkSize = segments.get(i).text().length();
            int dim = embeddings.get(i).dimension();
            log.info("Chunk {}/{}: taille={} chars, dimension={}", i + 1, segments.size(), chunkSize, dim);
        }
        if (segments.size() > maxLogged) {
            log.info("... {} chunks non logges", segments.size() - maxLogged);
        }
    }

    private String extractPdfText(Resource resource) {
        try (InputStream in = resource.getInputStream();
             PDDocument document = Loader.loadPDF(in.readAllBytes())) {
            PDFTextStripper stripper = new PDFTextStripper();
            String raw = stripper.getText(document);
            return raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
        } catch (IOException e) {
            throw new IllegalStateException("Erreur lecture PDF: " + pdfPath, e);
        }
    }

    private static List<String> chunkText(String text, int size, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text.isBlank()) {
            return chunks;
        }
        int start = 0;
        int step = Math.max(1, size - overlap);
        while (start < text.length()) {
            int end = Math.min(text.length(), start + size);
            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            start += step;
        }
        return chunks;
    }
}
