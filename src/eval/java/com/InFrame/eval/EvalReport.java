package com.InFrame.eval;

import com.InFrame.eval.EvalQuerySet.EvalQuery;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

// 평가 결과를 Markdown 리포트로 만든다
public final class EvalReport {

    /**
     * @param ranked 검색 결과 체험 키(1위부터)
     * @param scores ranked 와 같은 순서의 검색 점수
     * @param parsed 질문에서 뽑은 검색어와 조건
     */
    public record QueryResult(EvalQuery query, List<String> ranked, List<Double> scores, long latencyMs, String parsed) {
    }

    private static final Map<String, String> TYPE_NAMES = new LinkedHashMap<>();

    static {
        TYPE_NAMES.put("direct", "분야를 바로 말함");
        TYPE_NAMES.put("vague", "분위기나 목적");
        TYPE_NAMES.put("constraint", "가격, 시간, 인원 조건");
        TYPE_NAMES.put("keyword", "고유한 단어");
        TYPE_NAMES.put("none", "맞는 체험 없음");
    }

    private EvalReport() {
    }

    public static String render(String label, String description, List<QueryResult> results,
                                Map<String, String> titles, int k) {
        List<QueryResult> answerable = results.stream().filter(r -> r.query().hasAnswer()).toList();
        List<QueryResult> unanswerable = results.stream().filter(r -> !r.query().hasAnswer()).toList();
        StringBuilder md = new StringBuilder();

        md.append("# RAG 검색 평가: ").append(label).append("\n\n");
        md.append("- 실행: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append("\n");
        md.append("- 설정: ").append(description).append("\n");
        md.append("- 질문 ").append(results.size()).append("개 (정답 있음 ").append(answerable.size())
                .append(", 맞는 체험 없음 ").append(unanswerable.size()).append("), 상위 ").append(k).append("개 기준\n\n");

        md.append("## 전체 (정답이 있는 질문 ").append(answerable.size()).append("개)\n\n");
        md.append("| Recall@").append(k).append(" | Precision@").append(k).append(" | Hit@").append(k)
                .append(" | MRR | nDCG@").append(k).append(" |\n|---|---|---|---|---|\n");
        md.append("|").append(metricsRow(answerable, k).substring(2)).append("\n\n");

        md.append("## 질문 종류별\n\n");
        md.append("| 종류 | 질문 수 | Recall@").append(k).append(" | Precision@").append(k).append(" | Hit@").append(k)
                .append(" | MRR | nDCG@").append(k).append(" |\n|---|---|---|---|---|---|---|\n");
        Map<String, List<QueryResult>> byType = answerable.stream()
                .collect(Collectors.groupingBy(r -> r.query().type(), LinkedHashMap::new, Collectors.toList()));
        TYPE_NAMES.keySet().stream().filter(byType::containsKey).forEach(type -> md
                .append("| ").append(TYPE_NAMES.get(type)).append(" | ").append(byType.get(type).size())
                .append(metricsRow(byType.get(type), k)).append("\n"));
        md.append("\n");

        md.append("## 맞는 체험이 없는 질문\n\n");
        long exposed = unanswerable.stream().filter(r -> !r.ranked().isEmpty()).count();
        md.append("오답 노출률: ").append(exposed).append("/").append(unanswerable.size())
                .append(" (추천을 하나라도 돌려준 질문 수)\n\n");
        md.append("| 질문 | 추천 수 | 상위 결과 |\n|---|---|---|\n");
        for (QueryResult r : unanswerable) {
            md.append("| ").append(r.query().query()).append(" | ").append(r.ranked().size()).append(" | ")
                    .append(formatRanked(r, titles, k)).append(" |\n");
        }
        md.append("\n");

        List<Long> latencies = results.stream().map(QueryResult::latencyMs).toList();
        md.append("## 응답 시간 (ms, 조건 추출과 임베딩 API 호출 포함)\n\n| 평균 | p50 | p95 | 최대 |\n|---|---|---|---|\n");
        md.append("| ").append(Math.round(latencies.stream().mapToLong(Long::longValue).average().orElse(0)))
                .append(" | ").append(EvalMetrics.percentile(latencies, 50))
                .append(" | ").append(EvalMetrics.percentile(latencies, 95))
                .append(" | ").append(latencies.stream().mapToLong(Long::longValue).max().orElse(0)).append(" |\n\n");

        md.append("## 질문별 결과\n\n괄호 안은 마지막 단계의 점수(리랭크하면 관련도 0~2, 아니면 검색 점수). [2], [1]은 정답 점수, 표시가 없으면 정답이 아님\n\n");
        md.append("| id | 종류 | 질문 | 추출한 검색어와 조건 | 상위 ").append(k).append("개 | Recall | RR | nDCG |\n|---|---|---|---|---|---|---|---|\n");
        for (QueryResult r : results) {
            EvalQuery q = r.query();
            md.append("| ").append(q.id()).append(" | ").append(TYPE_NAMES.getOrDefault(q.type(), q.type()))
                    .append(" | ").append(q.query()).append(" | ").append(r.parsed())
                    .append(" | ").append(formatRanked(r, titles, k));
            if (q.hasAnswer()) {
                md.append(" | ").append(fmt(EvalMetrics.recall(r.ranked(), q.relevant(), k)))
                        .append(" | ").append(fmt(EvalMetrics.reciprocalRank(r.ranked(), q.relevant(), k)))
                        .append(" | ").append(fmt(EvalMetrics.ndcg(r.ranked(), q.relevant(), k))).append(" |\n");
            } else {
                md.append(" | - | - | - |\n");
            }
        }
        return md.toString();
    }

    private static String metricsRow(List<QueryResult> results, int k) {
        return " | " + fmt(avg(results, r -> EvalMetrics.recall(r.ranked(), r.query().relevant(), k)))
                + " | " + fmt(avg(results, r -> EvalMetrics.precision(r.ranked(), r.query().relevant(), k)))
                + " | " + fmt(avg(results, r -> EvalMetrics.hit(r.ranked(), r.query().relevant(), k)))
                + " | " + fmt(avg(results, r -> EvalMetrics.reciprocalRank(r.ranked(), r.query().relevant(), k)))
                + " | " + fmt(avg(results, r -> EvalMetrics.ndcg(r.ranked(), r.query().relevant(), k))) + " |";
    }

    private static String formatRanked(QueryResult r, Map<String, String> titles, int k) {
        if (r.ranked().isEmpty()) {
            return "(없음)";
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < Math.min(k, r.ranked().size()); i++) {
            String key = r.ranked().get(i);
            Integer grade = r.query().relevant().get(key);
            lines.add(key + " " + titles.getOrDefault(key, "") + " (" + fmt(r.scores().get(i)) + ")"
                    + (grade == null ? "" : " [" + grade + "]"));
        }
        return String.join("<br>", lines);
    }

    private static double avg(List<QueryResult> results, ToDoubleFunction<QueryResult> metric) {
        return results.stream().mapToDouble(metric).average().orElse(0);
    }

    private static String fmt(double value) {
        return String.format("%.3f", value);
    }
}
