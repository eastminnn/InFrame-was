package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.query.ParsedQuery;
import com.InFrame.domains.experience.recommend.query.SearchConditions;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder.Op;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

// pgvector 코사인 유사도 검색. 가격, 시간, 인원 조건은 메타데이터 필터로 건다
@Component
@RequiredArgsConstructor
public class VectorExperienceRetriever implements ExperienceRetriever {

    private final VectorStore vectorStore;

    @Override
    public List<Retrieved> retrieve(ParsedQuery query, int topK) {
        List<Document> documents = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query.searchText())
                        .topK(topK)
                        .filterExpression(filter(query.conditions()))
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

    static Filter.Expression filter(SearchConditions c) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        Op op = b.eq("type", "experience");
        if (c.minPrice() != null) op = b.and(op, b.gte("price", c.minPrice()));
        if (c.maxPrice() != null) op = b.and(op, b.lte("price", c.maxPrice()));
        if (c.minDuration() != null) op = b.and(op, b.gte("durationInHours", c.minDuration()));
        if (c.maxDuration() != null) op = b.and(op, b.lte("durationInHours", c.maxDuration()));
        if (c.minCapacity() != null) op = b.and(op, b.gte("maxCapacityPerSlot", c.minCapacity()));
        return op.build();
    }
}
