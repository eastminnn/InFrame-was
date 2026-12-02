package com.InFrame.domains.experience.recommend.rerank;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

// 리랭크하지 않고 검색 순서와 점수를 그대로 쓴다 (비교 기준)
@Component
@ConditionalOnProperty(name = "app.recommend.reranker", havingValue = "none")
public class NoopReranker implements Reranker {

    @Override
    public int candidateCount(int topK) {
        return topK;
    }

    @Override
    public List<Reranked> rerank(String query, List<Candidate> candidates, int topK) {
        return candidates.stream().limit(topK).map(c -> new Reranked(c.experienceId(), c.score())).toList();
    }
}
