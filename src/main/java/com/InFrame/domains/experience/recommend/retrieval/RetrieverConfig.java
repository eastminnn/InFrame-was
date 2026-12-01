package com.InFrame.domains.experience.recommend.retrieval;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

// 추천에 쓸 검색 방식을 app.recommend.retriever 로 고른다: vector, keyword, hybrid
@Configuration
public class RetrieverConfig {

    @Bean
    @Primary
    public ExperienceRetriever experienceRetriever(@Value("${app.recommend.retriever:vector}") String name,
                                                   VectorExperienceRetriever vector,
                                                   KeywordExperienceRetriever keyword,
                                                   HybridExperienceRetriever hybrid) {
        return switch (name) {
            case "vector" -> vector;
            case "keyword" -> keyword;
            case "hybrid" -> hybrid;
            default -> throw new IllegalArgumentException("app.recommend.retriever 값이 잘못됐습니다: " + name);
        };
    }
}
