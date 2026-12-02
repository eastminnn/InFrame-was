package com.InFrame.domains.experience.recommend.rerank;

import java.util.List;

// 검색 후보를 질문과 함께 다시 평가해 순서를 정한다. 구현은 app.recommend.reranker 로 고른다
public interface Reranker {

    /** 검색 단계에서 받을 후보 수 */
    int candidateCount(int topK);

    /** @return 다시 정한 순서의 후보. 관련 없는 후보는 뺄 수 있다 */
    List<Reranked> rerank(String query, List<Candidate> candidates, int topK);

    /** @param score 리랭커가 매긴 점수 */
    record Reranked(Long experienceId, double score) {
    }
}
