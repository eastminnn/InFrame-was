package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.query.ParsedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 벡터 검색과 키워드 검색의 순위를 RRF(Reciprocal Rank Fusion)로 합친다.
 * 점수 = 각 검색에서의 1 / (K + 순위) 의 합. 두 검색의 점수 단위가 달라도 순위만으로 합칠 수 있다.
 */
@Component
@RequiredArgsConstructor
public class HybridExperienceRetriever implements ExperienceRetriever {

    // RRF 논문(Cormack et al., 2009)의 기본값. 상위 몇 개 순위 차이가 점수를 지나치게 가르지 않게 한다
    static final int RRF_K = 60;
    // 합치기 전에 각 검색에서 가져올 후보 수
    static final int CANDIDATES = 20;

    private final VectorExperienceRetriever vectorRetriever;
    private final KeywordExperienceRetriever keywordRetriever;

    @Override
    public List<Retrieved> retrieve(ParsedQuery query, int topK) {
        int candidates = Math.max(topK, CANDIDATES);
        return fuse(List.of(
                vectorRetriever.retrieve(query, candidates),
                keywordRetriever.retrieve(query, candidates)), topK);
    }

    static List<Retrieved> fuse(List<List<Retrieved>> rankings, int topK) {
        Map<Long, Double> scores = new LinkedHashMap<>();
        for (List<Retrieved> ranking : rankings) {
            for (int rank = 0; rank < ranking.size(); rank++) {
                scores.merge(ranking.get(rank).experienceId(), 1.0 / (RRF_K + rank + 1), Double::sum);
            }
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(topK)
                .map(e -> new Retrieved(e.getKey(), e.getValue()))
                .toList();
    }
}
