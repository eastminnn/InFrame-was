package com.InFrame.domains.experience.recommend;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.host.entity.Host;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 체험을 VectorDB 문서로 만들어 저장한다. 서비스와 평가 데이터 적재가 같은 문서 형식을 쓰도록 분리
@Slf4j
@Component
@RequiredArgsConstructor
public class ExperienceIndexer {
    private final VectorStore vectorStore;

    // 체험 정보를 VectorDB에 인덱싱
    public void index(Experience experience) {
        try {
            vectorStore.add(List.of(toDocument(experience)));
            log.info("Indexed experience {} into VectorStore", experience.getId());
        } catch (Exception e) {
            // 인덱싱 작업이 실패하더라도, 체험 생성 트랜잭션은 롤백시키지 않음
            log.error("Failed to index experience {} into VectorStore", experience.getId(), e);
        }
    }

    public Document toDocument(Experience experience) {
        // 1. AI가 이해할 수 있도록 엔티티 정보를 텍스트로 변환
        String content = buildExperienceContent(experience);

        // 2. 메타데이터 설정 (필터링 및 식별용)
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("experienceId", experience.getId());
        metadata.put("hostId", experience.getHost().getId());
        metadata.put("type", "experience");
        metadata.put("title", experience.getTitle());

        if (experience.getProfessionalField() != null) {
            metadata.put("professionalField", experience.getProfessionalField().name());
        }
        if (experience.getDetailField() != null) {
            metadata.put("detailField", experience.getDetailField().name());
        }

        // 3. Document 객체 생성
        return new Document(content, metadata);
    }

    // VectorDB에 저장할 텍스트 생성
    private String buildExperienceContent(Experience e) {
        Host h = e.getHost();

        StringBuilder sb = new StringBuilder();

        if (h != null) {
            sb.append("호스트 사업장 이름: ").append(h.getBusinessName()).append("\n");
            if (h.getCategory() != null) sb.append("호스트 카테고리: ").append(h.getCategory().getDescription()).append("\n");
            if (h.getDescription() != null) sb.append("호스트 소개: ").append(h.getDescription()).append("\n");
            if (h.getAddressBase() != null) sb.append("위치: ").append(h.getAddressBase()).append("\n");
        }

        if (e.getTitle() != null) sb.append("체험 제목: ").append(e.getTitle()).append("\n");
        if (e.getDescription() != null) sb.append("체험 설명: ").append(e.getDescription()).append("\n");
        if (e.getProfessionalField() != null) sb.append("전문 분야: ").append(e.getProfessionalField().getDescription()).append("\n");
        if (e.getDetailField() != null) sb.append("세부 분야: ").append(e.getDetailField().getDescription()).append("\n");
        if (e.getCertifications() != null) sb.append("보유 자격증/인증: ").append(e.getCertifications()).append("\n");
        sb.append("가격: ").append(e.getPrice()).append("원\n");
        sb.append("소요 시간: ").append(e.getDurationInHours()).append("시간\n");
        if (e.getMaxCapacityPerSlot() > 0) sb.append("최대 인원: ").append(e.getMaxCapacityPerSlot()).append("명\n");

        return sb.toString();
    }
}
