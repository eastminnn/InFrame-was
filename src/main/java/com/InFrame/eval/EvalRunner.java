package com.InFrame.eval;

import com.InFrame.domains.experience.resdto.ExperienceResponseDto;
import com.InFrame.domains.experience.service.ExperienceService;
import com.InFrame.eval.EvalQuerySet.EvalQuery;
import com.InFrame.eval.EvalReport.QueryResult;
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
 * 평가 데이터 적재 후 질문을 실제 추천 메서드로 실행하고 리포트를 남긴 뒤 종료한다.
 * 실행: ./gradlew bootRun --args='--spring.profiles.active=local,eval --app.eval.run=true --app.eval.label=baseline'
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
    private final ExperienceService experienceService;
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
        experienceService.recommendExperiences("워밍업", K);

        List<QueryResult> results = new ArrayList<>();
        for (EvalQuery query : queries) {
            long start = System.nanoTime();
            List<ExperienceResponseDto> recommended = experienceService.recommendExperiences(query.query(), K);
            long latencyMs = (System.nanoTime() - start) / 1_000_000;
            List<String> ranked = recommended.stream()
                    .map(dto -> keyById.getOrDefault(dto.experienceId(), "?" + dto.experienceId()))
                    .toList();
            results.add(new QueryResult(query, ranked, latencyMs));
        }

        String description = "임베딩 " + environment.getProperty("spring.ai.openai.embedding.options.model", "?")
                + ", 현재 추천 코드(ExperienceService.recommendExperiences)";
        String report = EvalReport.render(label, description, results, titles, K);

        Files.createDirectories(reportDir);
        Path file = reportDir.resolve(label + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".md");
        Files.writeString(file, report);
        log.info("[EVAL] 리포트 저장: {}", file.toAbsolutePath());

        System.exit(SpringApplication.exit(context, () -> 0));
    }

    private EvalQuerySet readQueries() throws IOException {
        try (InputStream in = new ClassPathResource(QUERIES_PATH).getInputStream()) {
            return objectMapper.readValue(in, EvalQuerySet.class);
        }
    }
}
