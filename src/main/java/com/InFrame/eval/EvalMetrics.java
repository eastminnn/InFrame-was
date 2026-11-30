package com.InFrame.eval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 검색 순위 지표. ranked 는 검색 결과의 체험 키(1위부터), relevant 는 정답 체험 키별 점수(1 또는 2).
 * 같은 체험이 여러 번 나오면 처음 나온 순위만 쓴다.
 */
public final class EvalMetrics {

    private EvalMetrics() {
    }

    // 정답 중 상위 k개에 들어온 비율
    public static double recall(List<String> ranked, Map<String, Integer> relevant, int k) {
        return (double) hits(ranked, relevant, k) / relevant.size();
    }

    // 상위 k개 중 정답 비율. 결과가 k개보다 적어도 분모는 k
    public static double precision(List<String> ranked, Map<String, Integer> relevant, int k) {
        return (double) hits(ranked, relevant, k) / k;
    }

    // 상위 k개에 정답이 하나라도 있으면 1
    public static double hit(List<String> ranked, Map<String, Integer> relevant, int k) {
        return hits(ranked, relevant, k) > 0 ? 1.0 : 0.0;
    }

    // 첫 정답 순위의 역수. 상위 k개에 없으면 0
    public static double reciprocalRank(List<String> ranked, Map<String, Integer> relevant, int k) {
        List<String> top = top(ranked, k);
        for (int i = 0; i < top.size(); i++) {
            if (relevant.containsKey(top.get(i))) {
                return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }

    // 점수(1, 2)를 순위로 깎아 더한 값(DCG)을, 정답을 점수 높은 순으로 놓았을 때의 값(IDCG)으로 나눈다
    public static double ndcg(List<String> ranked, Map<String, Integer> relevant, int k) {
        List<String> top = top(ranked, k);
        double dcg = 0;
        for (int i = 0; i < top.size(); i++) {
            dcg += relevant.getOrDefault(top.get(i), 0) / log2(i + 2);
        }
        List<Integer> ideal = relevant.values().stream().sorted(Comparator.reverseOrder()).limit(k).toList();
        double idcg = 0;
        for (int i = 0; i < ideal.size(); i++) {
            idcg += ideal.get(i) / log2(i + 2);
        }
        return dcg / idcg;
    }

    // 가장 가까운 순위 방식: 정렬한 값에서 ceil(p/100 * n) 번째
    public static long percentile(List<Long> values, int p) {
        List<Long> sorted = values.stream().sorted().toList();
        int rank = (int) Math.ceil(p / 100.0 * sorted.size());
        return sorted.get(Math.max(rank, 1) - 1);
    }

    private static int hits(List<String> ranked, Map<String, Integer> relevant, int k) {
        return (int) top(ranked, k).stream().filter(relevant::containsKey).count();
    }

    private static List<String> top(List<String> ranked, int k) {
        return new ArrayList<>(new LinkedHashSet<>(ranked)).stream().limit(k).toList();
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
