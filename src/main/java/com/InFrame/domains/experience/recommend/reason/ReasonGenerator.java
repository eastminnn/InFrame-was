package com.InFrame.domains.experience.recommend.reason;

import java.util.List;
import java.util.Map;

// 추천된 체험마다 질문에 왜 맞는지 설명을 만든다. 구현은 app.recommend.reason 으로 고른다
public interface ReasonGenerator {

    /** @return 체험 ID → 추천 이유. 만들지 못한 체험은 빠진다 */
    Map<Long, String> generate(String query, List<ReasonTarget> targets);

    /** @param context 이유의 근거로 쓸 체험 정보 */
    record ReasonTarget(Long experienceId, String context) {
    }
}
