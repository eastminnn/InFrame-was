package com.InFrame.eval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// 손으로 계산한 값과 비교
class EvalMetricsTest {

    // 정답: a(2점), b(1점), c(1점)
    private static final Map<String, Integer> RELEVANT = Map.of("a", 2, "b", 1, "c", 1);
    // 결과 5개 중 2위 b, 4위 a 가 정답
    private static final List<String> RANKED = List.of("x", "b", "y", "a", "z");

    @Test
    @DisplayName("Recall@5: 정답 3개 중 2개 → 2/3")
    void recall() {
        assertThat(EvalMetrics.recall(RANKED, RELEVANT, 5)).isCloseTo(2.0 / 3, within(1e-9));
    }

    @Test
    @DisplayName("Precision@5: 5개 중 정답 2개 → 0.4. 결과가 5개보다 적어도 분모는 5")
    void precision() {
        assertThat(EvalMetrics.precision(RANKED, RELEVANT, 5)).isCloseTo(0.4, within(1e-9));
        assertThat(EvalMetrics.precision(List.of("a"), RELEVANT, 5)).isCloseTo(0.2, within(1e-9));
    }

    @Test
    @DisplayName("Hit@5: 정답이 하나라도 있으면 1, 없으면 0")
    void hit() {
        assertThat(EvalMetrics.hit(RANKED, RELEVANT, 5)).isEqualTo(1.0);
        assertThat(EvalMetrics.hit(List.of("x", "y"), RELEVANT, 5)).isEqualTo(0.0);
    }

    @Test
    @DisplayName("RR: 첫 정답이 2위 → 0.5, 정답이 없으면 0")
    void reciprocalRank() {
        assertThat(EvalMetrics.reciprocalRank(RANKED, RELEVANT, 5)).isCloseTo(0.5, within(1e-9));
        assertThat(EvalMetrics.reciprocalRank(List.of("x"), RELEVANT, 5)).isEqualTo(0.0);
    }

    @Test
    @DisplayName("nDCG@5: DCG = 1/log2(3) + 2/log2(5), IDCG = 2/log2(2) + 1/log2(3) + 1/log2(4)")
    void ndcg() {
        double dcg = 1 / log2(3) + 2 / log2(5);
        double idcg = 2 / log2(2) + 1 / log2(3) + 1 / log2(4);
        assertThat(EvalMetrics.ndcg(RANKED, RELEVANT, 5)).isCloseTo(dcg / idcg, within(1e-9));
    }

    @Test
    @DisplayName("nDCG@5: 정답 순서대로 나오면 1")
    void ndcgPerfect() {
        assertThat(EvalMetrics.ndcg(List.of("a", "b", "c"), RELEVANT, 5)).isCloseTo(1.0, within(1e-9));
    }

    @Test
    @DisplayName("같은 체험이 두 번 나오면 한 번만 센다")
    void duplicatesCountedOnce() {
        List<String> ranked = List.of("a", "a", "x");
        assertThat(EvalMetrics.recall(ranked, RELEVANT, 5)).isCloseTo(1.0 / 3, within(1e-9));
        assertThat(EvalMetrics.precision(ranked, RELEVANT, 5)).isCloseTo(0.2, within(1e-9));
    }

    @Test
    @DisplayName("백분위수: 정렬 후 가장 가까운 순위 방식")
    void percentile() {
        List<Long> values = List.of(10L, 20L, 30L, 40L, 100L);
        assertThat(EvalMetrics.percentile(values, 50)).isEqualTo(30L);
        assertThat(EvalMetrics.percentile(values, 95)).isEqualTo(100L);
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
