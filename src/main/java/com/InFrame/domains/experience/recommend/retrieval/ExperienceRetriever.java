package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.query.ParsedQuery;

import java.util.List;

// 질문으로 관련 체험을 찾는 단계. 검색 방식(벡터, 키워드, 하이브리드 등)마다 구현을 둔다
public interface ExperienceRetriever {

    /** @return 관련도 높은 순서의 체험 ID와 점수. 조건에 맞지 않는 체험은 넣지 않는다 */
    List<Retrieved> retrieve(ParsedQuery query, int topK);

    /** @param score 검색 방식이 매긴 점수. 벡터 검색은 코사인 유사도(1 - 거리) */
    record Retrieved(Long experienceId, double score) {
    }
}
