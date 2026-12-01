package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.entity.Experience;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 체험을 VectorDB 문서와 키워드 색인에 저장한다. 서비스와 평가 데이터 적재가 같은 문서 형식을 쓰도록 분리
@Slf4j
@Component
@RequiredArgsConstructor
public class ExperienceIndexer {

    // 문서 내용이나 메타데이터 형식을 바꾸면 올린다. 버전이 다른 문서는 서버 시작 시 다시 인덱싱된다 (ExperienceReindexer)
    public static final int FORMAT_VERSION = 2;

    private final VectorStore vectorStore;
    private final ExperienceKeywordIndex keywordIndex;

    // 체험 정보를 VectorDB와 키워드 색인에 인덱싱
    // 실패해도 체험 생성 트랜잭션은 롤백시키지 않는다. 빠진 벡터 문서는 서버 시작 시 채워진다 (ExperienceReindexer)
    public void index(Experience experience) {
        try {
            vectorStore.add(List.of(toDocument(experience)));
            log.info("Indexed experience {} into VectorStore", experience.getId());
        } catch (Exception e) {
            log.error("Failed to index experience {} into VectorStore", experience.getId(), e);
        }
        try {
            keywordIndex.index(experience);
        } catch (Exception e) {
            log.error("Failed to index experience {} into keyword index", experience.getId(), e);
        }
    }

    public Document toDocument(Experience experience) {
        // 1. AI가 이해할 수 있도록 엔티티 정보를 텍스트로 변환
        String content = content(experience);

        // 2. 메타데이터 설정 (필터링 및 식별용)
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("experienceId", experience.getId());
        metadata.put("hostId", experience.getHost().getId());
        metadata.put("type", "experience");
        metadata.put("formatVersion", FORMAT_VERSION);
        metadata.put("title", experience.getTitle());
        metadata.put("price", experience.getPrice());
        metadata.put("durationInHours", experience.getDurationInHours());
        metadata.put("maxCapacityPerSlot", experience.getMaxCapacityPerSlot());

        if (experience.getProfessionalField() != null) {
            metadata.put("professionalField", experience.getProfessionalField().name());
        }
        if (experience.getDetailField() != null) {
            metadata.put("detailField", experience.getDetailField().name());
        }

        // 3. Document 객체 생성
        return new Document(content, metadata);
    }

    // 검색할 텍스트. 체험 내용만 항목 이름 없이 넣는다 (벡터 문서와 키워드 색인이 같이 쓴다)
    // 호스트 정보와 가격, 시간, 인원은 평가에서 순위를 개선하지 못해 뺐다 (docs/eval/02-document-format.md)
    public static String content(Experience e) {
        StringBuilder sb = new StringBuilder();
        appendLine(sb, e.getTitle());
        appendLine(sb, e.getDescription());
        if (e.getProfessionalField() != null) appendLine(sb, e.getProfessionalField().getDescription());
        if (e.getDetailField() != null) appendLine(sb, e.getDetailField().getDescription());
        appendLine(sb, e.getCertifications());
        return sb.toString();
    }

    private static void appendLine(StringBuilder sb, String value) {
        if (value != null && !value.isBlank()) sb.append(value).append("\n");
    }
}
