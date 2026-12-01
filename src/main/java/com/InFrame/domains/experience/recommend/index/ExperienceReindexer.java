package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 서버 시작 시 MySQL 체험과 pgvector 문서를 비교해 맞춘다.
 * - 문서가 없거나 형식 버전이 다른 체험: 다시 인덱싱 (형식 변경, 등록 때 인덱싱 실패)
 * - MySQL에 없는 체험의 문서: 삭제
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.recommend.reindex-on-startup", havingValue = "true")
public class ExperienceReindexer {

    private static final String INDEXED_SQL = """
            SELECT metadata->>'experienceId' AS experience_id, metadata->>'formatVersion' AS format_version
            FROM vector_store
            WHERE metadata->>'type' = 'experience'
            """;
    private static final int BATCH_SIZE = 50;

    private final JdbcTemplate pgJdbcTemplate;
    private final VectorStore vectorStore;
    private final ExperienceRepository experienceRepository;
    private final ExperienceIndexer indexer;

    public ExperienceReindexer(@Qualifier("pgJdbcTemplate") JdbcTemplate pgJdbcTemplate, VectorStore vectorStore,
                               ExperienceRepository experienceRepository, ExperienceIndexer indexer) {
        this.pgJdbcTemplate = pgJdbcTemplate;
        this.vectorStore = vectorStore;
        this.experienceRepository = experienceRepository;
        this.indexer = indexer;
    }

    /** @param formatVersion 문서에 기록된 형식 버전. 기록이 없으면 null */
    record IndexedDocument(Long experienceId, String formatVersion) {
    }

    /**
     * @param toIndex  다시 인덱싱할 체험. 기존 문서가 있으면 지우고 넣는다
     * @param orphaned MySQL에 없는 체험. 문서만 지운다
     */
    record Plan(List<Long> toIndex, List<Long> orphaned) {
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            reindex();
        } catch (Exception e) {
            // 다시 인덱싱이 실패해도 서버는 띄운다. 다음 시작 때 다시 시도한다
            log.error("[REINDEX] 체험 문서 다시 인덱싱 실패", e);
        }
    }

    public Plan reindex() {
        List<IndexedDocument> indexed = pgJdbcTemplate.query(INDEXED_SQL, (rs, i) -> new IndexedDocument(
                parseId(rs.getString("experience_id")), rs.getString("format_version")));
        Plan plan = plan(indexed, experienceRepository.findAllIds(), ExperienceIndexer.FORMAT_VERSION);

        if (plan.toIndex().isEmpty() && plan.orphaned().isEmpty()) {
            log.info("[REINDEX] 모든 체험 문서가 최신 형식(v{})입니다", ExperienceIndexer.FORMAT_VERSION);
            return plan;
        }

        // 묶음마다 지우고 바로 넣어서, 문서가 비는 시간을 묶음 하나 처리 시간으로 줄인다
        for (List<Long> batch : partition(plan.toIndex())) {
            deleteByExperienceIds(batch);
            List<Document> documents = experienceRepository.findAllByIdWithHost(batch).stream()
                    .map(indexer::toDocument)
                    .toList();
            vectorStore.add(documents);
        }
        for (List<Long> batch : partition(plan.orphaned())) {
            deleteByExperienceIds(batch);
        }
        log.info("[REINDEX] 다시 인덱싱 {}개, 삭제 {}개 (형식 v{})",
                plan.toIndex().size(), plan.orphaned().size(), ExperienceIndexer.FORMAT_VERSION);
        return plan;
    }

    static Plan plan(List<IndexedDocument> indexed, Collection<Long> experienceIds, int formatVersion) {
        String current = String.valueOf(formatVersion);
        Set<Long> upToDate = new HashSet<>();
        Set<Long> stale = new HashSet<>();
        for (IndexedDocument doc : indexed) {
            if (doc.experienceId() == null) continue;
            (current.equals(doc.formatVersion()) ? upToDate : stale).add(doc.experienceId());
        }
        // 같은 체험에 예전 문서가 하나라도 남아 있으면 다시 인덱싱
        upToDate.removeAll(stale);

        Set<Long> existing = new HashSet<>(experienceIds);
        List<Long> toIndex = experienceIds.stream().filter(id -> !upToDate.contains(id)).sorted().toList();
        List<Long> orphaned = indexed.stream()
                .map(IndexedDocument::experienceId)
                .filter(Objects::nonNull)
                .filter(id -> !existing.contains(id))
                .distinct().sorted().toList();
        return new Plan(toIndex, orphaned);
    }

    private void deleteByExperienceIds(List<Long> ids) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        vectorStore.delete(b.in("experienceId", new ArrayList<Object>(ids)).build());
    }

    private static List<List<Long>> partition(List<Long> ids) {
        List<List<Long>> batches = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += BATCH_SIZE) {
            batches.add(ids.subList(i, Math.min(i + BATCH_SIZE, ids.size())));
        }
        return batches;
    }

    private static Long parseId(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
