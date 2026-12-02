package com.InFrame.eval;

import com.InFrame.domains.experience.recommend.ExperienceRecommender;
import com.InFrame.domains.experience.recommend.ExperienceRecommender.Recommendation;
import com.InFrame.eval.EvalQuerySet.EvalQuery;
import com.InFrame.eval.EvalFaithfulnessJudge.Item;
import com.InFrame.eval.EvalFaithfulnessJudge.Verdict;
import com.InFrame.eval.EvalReport.QueryResult;
import com.InFrame.eval.EvalReport.ReasonCheck;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 평가 데이터 적재 후 질문을 실제 추천 로직(ExperienceRecommender)으로 실행하고 리포트를 남긴 뒤 종료한다.
 * 실행: ./gradlew evalRun -Plabel=baseline
 * 리포트: build/eval/{label}-{시각}.md
 */
@Slf4j
@Component
@Profile("eval")
@Order(2)
@ConditionalOnProperty(name = "app.eval.run", havingValue = "true")
@RequiredArgsConstructor
public class EvalRunner implements ApplicationRunner {

    private static final int K = 5;
    private static final String QUERIES_PATH = "eval/queries.json";

    private final EvalCatalogLoader loader;
    private final ExperienceRecommender recommender;
    private final EvalFaithfulnessJudge judge;
    private final ObjectMapper objectMapper;
    private final Environment environment;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(ApplicationArguments args) throws IOException {
        String label = environment.getProperty("app.eval.label", "baseline");
        Path reportDir = Path.of(environment.getProperty("app.eval.report-dir", "build/eval"));

        Map<Long, String> keyById = new HashMap<>();
        loader.experienceIds().forEach((key, id) -> keyById.put(id, key));
        Map<String, String> titles = new HashMap<>();
        loader.catalog().hosts().forEach(h -> h.experiences().forEach(e -> titles.put(e.key(), e.title())));

        List<EvalQuery> queries = readQueries().queries();

        // 첫 호출은 커넥션과 HTTP 클라이언트 준비 시간이 섞이므로 측정에서 뺀다
        recommender.recommend("워밍업", K);

        List<QueryResult> results = new ArrayList<>();
        for (EvalQuery query : queries) {
            long start = System.nanoTime();
            ExperienceRecommender.Result result = recommender.recommendWithDetail(query.query(), K);
            long latencyMs = (System.nanoTime() - start) / 1_000_000;
            List<Recommendation> recommended = result.recommendations();
            List<String> ranked = recommended.stream()
                    .map(r -> keyById.getOrDefault(r.experience().experienceId(), "?" + r.experience().experienceId()))
                    .toList();
            List<Double> scores = recommended.stream().map(Recommendation::score).toList();
            results.add(new QueryResult(query, ranked, scores, latencyMs, result.parsed().describe(),
                    checkReasons(query.query(), recommended)));
        }

        String description = "임베딩 " + environment.getProperty("spring.ai.openai.embedding.options.model", "?")
                + ", 검색 " + recommender.retrieverName();
        String report = EvalReport.render(label, description, results, titles, K);

        Files.createDirectories(reportDir);
        Path file = reportDir.resolve(label + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".md");
        Files.writeString(file, report);
        log.info("[EVAL] 리포트 저장: {}", file.toAbsolutePath());

        System.exit(SpringApplication.exit(context, () -> 0));
    }

    // 응답 시간 측정이 끝난 뒤 별도 모델로 추천 이유의 근거를 판정한다
    private List<ReasonCheck> checkReasons(String query, List<Recommendation> recommended) {
        List<Item> items = recommended.stream()
                .filter(r -> r.reason() != null)
                .map(r -> new Item(r.experience().experienceId(), r.context(), r.reason()))
                .toList();
        Map<Long, Verdict> verdicts = Map.of();
        if (!items.isEmpty()) {
            try {
                verdicts = judge.judge(query, items);
            } catch (Exception e) {
                log.warn("[EVAL] 근거 판정 실패: {}", e.getMessage());
            }
        }
        List<ReasonCheck> checks = new ArrayList<>();
        for (Recommendation r : recommended) {
            Verdict v = r.reason() == null ? null : verdicts.get(r.experience().experienceId());
            checks.add(new ReasonCheck(r.reason(), v == null ? null : v.faithful(), v == null ? List.of() : v.unsupported()));
        }
        return checks;
    }

    private EvalQuerySet readQueries() throws IOException {
        try (InputStream in = new ClassPathResource(QUERIES_PATH).getInputStream()) {
            return objectMapper.readValue(in, EvalQuerySet.class);
        }
    }
}
