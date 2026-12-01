package com.InFrame.eval;

import java.util.List;
import java.util.Map;

// RAG 평가 질문과 정답 (src/main/resources/eval/queries.json)
public record EvalQuerySet(String note, List<EvalQuery> queries) {

    /**
     * @param type     direct(분야를 바로 말함), vague(분위기나 목적), constraint(가격, 시간, 인원 조건),
     *                 keyword(고유한 단어), none(맞는 체험 없음)
     * @param relevant 정답 체험 키별 점수. 2: 꼭 나와야 함, 1: 나와도 맞음. none 은 비어 있다
     */
    public record EvalQuery(String id, String type, String query, Map<String, Integer> relevant) {
        public boolean hasAnswer() {
            return !relevant.isEmpty();
        }
    }
}
