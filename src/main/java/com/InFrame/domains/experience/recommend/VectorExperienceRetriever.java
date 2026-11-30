package com.InFrame.domains.experience.recommend;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

// pgvector 코사인 유사도 검색
@Component
@RequiredArgsConstructor
public class VectorExperienceRetriever implements ExperienceRetriever {

    private final VectorStore vectorStore;

    @Override
    public List<Retrieved> retrieve(String query, int topK) {
        List<Document> documents = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .filterExpression("type == 'experience'")
                        .build()
        );

        // 메타데이터에 체험 ID가 없는 문서는 건너뛴다
        return documents.stream()
                .map(doc -> {
                    Object id = doc.getMetadata().get("experienceId");
                    if (id == null) return null;
                    double score = doc.getScore() == null ? 0 : doc.getScore();
                    return new Retrieved(Long.valueOf(id.toString()), score);
                })
                .filter(Objects::nonNull)
                .toList();
    }
}
