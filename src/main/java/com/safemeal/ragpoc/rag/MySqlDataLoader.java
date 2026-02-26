package com.safemeal.ragpoc.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class MySqlDataLoader {

    private static final Logger log = LoggerFactory.getLogger(MySqlDataLoader.class);

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final boolean mysqlEnabled;
    private final String table;
    private final String idColumn;
    private final List<String> columns;

    public MySqlDataLoader(
            JdbcTemplate jdbcTemplate,
            EmbeddingModel embeddingModel,
            EmbeddingStore<TextSegment> embeddingStore,
            @Value("${rag.mysql-enabled:true}") boolean mysqlEnabled,
            @Value("${rag.mysql-table}") String table,
            @Value("${rag.mysql-id-column:id}") String idColumn,
            @Value("${rag.mysql-columns}") String columnsCsv
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.mysqlEnabled = mysqlEnabled;
        this.table = table;
        this.idColumn = idColumn;
        this.columns = parseColumns(columnsCsv);
    }

    @PostConstruct
    public void loadData() {
        if (!mysqlEnabled) {
            log.info("MySQL loader desactive (rag.mysql-enabled=false).");
            return;
        }
        if (columns.isEmpty()) {
            log.warn("Aucune colonne configuree pour l'indexation (rag.mysql-columns).");
            return;
        }

        String sql = buildSql();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        if (rows.isEmpty()) {
            log.info("Table {} vide, rien a indexer.", table);
            return;
        }

        List<TextSegment> segments = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String text = buildRowText(row);
            if (!text.isBlank()) {
                segments.add(TextSegment.from(text));
            }
        }

        if (segments.isEmpty()) {
            log.warn("Aucun segment cree depuis la table {}.", table);
            return;
        }

        Response<List<Embedding>> response = embeddingModel.embedAll(segments);
        List<Embedding> embeddings = response.content();
        for (int i = 0; i < segments.size(); i++) {
            embeddingStore.add(embeddings.get(i), segments.get(i));
        }
        int dimension = embeddings.isEmpty() ? 0 : embeddings.get(0).dimension();
        log.info("MySQL indexe: {} segments, dimension embedding={}", segments.size(), dimension);
    }

    private String buildSql() {
        String selectCols = idColumn + ", " + String.join(", ", columns);
        return "SELECT " + selectCols + " FROM " + table;
    }

    private String buildRowText(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        Object id = row.get(idColumn);
        if (id != null) {
            sb.append("id=").append(id).append(". ");
        }
        for (String col : columns) {
            Object value = row.get(col);
            if (value != null) {
                String s = String.valueOf(value).trim();
                if (!s.isEmpty()) {
                    sb.append(col).append(": ").append(s).append(". ");
                }
            }
        }
        return sb.toString().trim();
    }

    private static List<String> parseColumns(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        String[] parts = csv.split(",");
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            String col = part.trim();
            if (!col.isEmpty()) {
                result.add(col);
            }
        }
        return result;
    }
}
