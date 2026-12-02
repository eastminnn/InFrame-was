package com.InFrame.eval;

import com.InFrame.eval.EvalQuerySet.EvalQuery;
import com.InFrame.eval.EvalReport.QueryResult;
import com.InFrame.eval.EvalReport.ReasonCheck;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EvalReportTest {

    @Test
    @DisplayName("정답이 있는 질문만 평균에 넣고, 맞는 체험이 없는 질문은 오답 노출률로 따로 센다")
    void render() {
        List<QueryResult> results = List.of(
                new QueryResult(new EvalQuery("q1", "direct", "도자기", Map.of("a", 2)), List.of("a", "x"), List.of(0.9, 0.5), 100, "조건 없음",
                        List.of(new ReasonCheck("도자기를 빚어요", true, List.of()), new ReasonCheck(null, null, List.of()))),
                new QueryResult(new EvalQuery("q2", "direct", "가죽", Map.of("b", 2)), List.of("x", "y"), List.of(0.4, 0.3), 200, "조건 없음",
                        List.of(new ReasonCheck("가죽을 다뤄요", false, List.of("가죽 공방")), new ReasonCheck("주차가 편해요", null, List.of()))),
                new QueryResult(new EvalQuery("q3", "none", "스쿠버", Map.of()), List.of("x"), List.of(0.2), 300, "조건 없음", List.of()));

        String md = EvalReport.render("test", "설정", results, Map.of("a", "도자기 체험"), 5);

        // 전체: Recall (1 + 0) / 2 = 0.5, Precision (0.2 + 0) / 2 = 0.1, Hit 0.5, MRR 0.5, nDCG 0.5
        assertThat(md).contains("| 0.500 | 0.100 | 0.500 | 0.500 | 0.500 |");
        assertThat(md).contains("오답 노출률: 1/1");
        assertThat(md).contains("a 도자기 체험 (0.900) [2]");
        assertThat(md).contains("| 200 | 200 | 300 | 300 |"); // 평균, p50, p95, 최대
        // 이유 3개 생성(추천 4개 중), 판정 2개 중 1개 근거 있음
        assertThat(md).contains("- 생성: 3/4", "- 근거 일치: 1/2 (50.0%)", "| q2 | 가죽 | x  | 가죽을 다뤄요 | 가죽 공방 |");
    }
}
