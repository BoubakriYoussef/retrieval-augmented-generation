package com.safemeal.ragpoc.api;

import com.safemeal.ragpoc.rag.Assistant;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.ContentMetadata;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.beans.factory.annotation.Value;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/rag")
public class RagController {

    private static final String NOT_FOUND = "Information non trouvée";

    private final Assistant assistant;
    private final ContentRetriever contentRetriever;
    private final double minAnswerScore;
    private final int minKeywordOverlap;

    public RagController(
            Assistant assistant,
            ContentRetriever contentRetriever,
            @Value("${rag.answer-min-score:0.75}") double minAnswerScore,
            @Value("${rag.keyword-min-overlap:1}") int minKeywordOverlap
    ) {
        this.assistant = assistant;
        this.contentRetriever = contentRetriever;
        this.minAnswerScore = minAnswerScore;
        this.minKeywordOverlap = minKeywordOverlap;
    }

    @PostMapping("/ask")
    public AskResponse ask(@RequestBody AskRequest request) {
        List<Content> contents = contentRetriever.retrieve(Query.from(request.question()));
        if (shouldReturnNotFound(contents, request.question())) {
            return new AskResponse(NOT_FOUND);
        }
        String answer = assistant.answer(request.question());
        return new AskResponse(answer);
    }

    @PostMapping("/ask-debug")
    public AskDebugResponse askDebug(@RequestBody AskRequest request) {
        List<Content> contents = contentRetriever.retrieve(Query.from(request.question()));
        List<Source> sources = contents.stream()
                .map(content -> new Source(
                        content.textSegment().text(),
                        readScore(content.metadata())
                ))
                .toList();
        if (shouldReturnNotFound(contents, request.question())) {
            return new AskDebugResponse(NOT_FOUND, sources);
        }
        String answer = assistant.answer(request.question());
        return new AskDebugResponse(answer, sources);
    }

    private Double readScore(Map<ContentMetadata, Object> metadata) {
        Object score = metadata.get(ContentMetadata.SCORE);
        return (score instanceof Double) ? (Double) score : null;
    }

    private boolean shouldReturnNotFound(List<Content> contents, String question) {
        if (contents.isEmpty()) {
            return true;
        }
        double maxScore = contents.stream()
                .map(c -> readScore(c.metadata()))
                .filter(s -> s != null)
                .mapToDouble(Double::doubleValue)
                .max()
                .orElse(0.0);
        if (maxScore < minAnswerScore) {
            return true;
        }
        if (minKeywordOverlap <= 0) {
            return false;
        }
        int overlap = keywordOverlap(question, contents);
        return overlap < minKeywordOverlap;
    }

    private int keywordOverlap(String question, List<Content> contents) {
        Set<String> questionTokens = tokenize(question);
        if (questionTokens.isEmpty()) {
            return 0;
        }
        Set<String> sourceTokens = contents.stream()
                .map(c -> c.textSegment().text())
                .map(RagController::tokenize)
                .flatMap(Set::stream)
                .collect(Collectors.toSet());
        int count = 0;
        for (String token : questionTokens) {
            if (sourceTokens.contains(token)) {
                count++;
            }
        }
        return count;
    }

    private static Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(text
                        .toLowerCase()
                        .replaceAll("[^a-z0-9àâçéèêëîïôûùüÿñæœ\\s]", " ")
                        .split("\\s+"))
                .filter(t -> t.length() >= 3)
                .collect(Collectors.toSet());
    }

    public record AskRequest(String question) {}

    public record AskResponse(String answer) {}

    public record AskDebugResponse(String answer, List<Source> sources) {}

    public record Source(String text, Double score) {}
}
