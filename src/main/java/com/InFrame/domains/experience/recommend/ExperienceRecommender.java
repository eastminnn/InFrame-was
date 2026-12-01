package com.InFrame.domains.experience.recommend;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.recommend.query.ParsedQuery;
import com.InFrame.domains.experience.recommend.query.QueryParser;
import com.InFrame.domains.experience.recommend.retrieval.ExperienceRetriever;
import com.InFrame.domains.experience.recommend.retrieval.ExperienceRetriever.Retrieved;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import com.InFrame.domains.experience.resdto.ExperienceResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

// AI 체험 추천: 조건 추출 → 검색 → MySQL 조회 → 검색 순서대로 응답
@Component
@RequiredArgsConstructor
public class ExperienceRecommender {

    private final QueryParser queryParser;
    private final ExperienceRetriever retriever;
    private final ExperienceRepository experienceRepository;

    /** @param score 검색 단계의 점수 (평가 리포트용) */
    public record Recommendation(ExperienceResponseDto experience, double score) {
    }

    /** @param parsed 질문에서 뽑은 검색어와 조건 (평가 리포트용) */
    public record Result(ParsedQuery parsed, List<Recommendation> recommendations) {
    }

    // 평가 리포트에 기록할 검색 방식 이름
    public String retrieverName() {
        return retriever.getClass().getSimpleName() + ", 조건 추출 " + queryParser.getClass().getSimpleName();
    }

    @Transactional(readOnly = true)
    public List<Recommendation> recommend(String query, int topK) {
        return recommendWithDetail(query, topK).recommendations();
    }

    @Transactional(readOnly = true)
    public Result recommendWithDetail(String query, int topK) {
        // 1. 질문에서 검색어와 조건 나누기
        ParsedQuery parsed = queryParser.parse(query);

        // 2. 검색
        List<Retrieved> retrieved = retriever.retrieve(parsed, topK);
        if (retrieved.isEmpty()) {
            return new Result(parsed, List.of());
        }

        // 3. MySQL에서 ID 목록으로 체험 정보 일괄 조회
        List<Long> ids = retrieved.stream().map(Retrieved::experienceId).distinct().toList();
        Map<Long, Experience> experiences = experienceRepository.findAllByIdWithHost(ids).stream()
                .collect(Collectors.toMap(Experience::getId, Function.identity()));

        // 4. 검색 순서를 유지. MySQL에 없는 체험(삭제 등)은 뺀다
        List<Recommendation> recommendations = retrieved.stream()
                .map(r -> {
                    Experience e = experiences.get(r.experienceId());
                    return e == null ? null : new Recommendation(ExperienceResponseDto.from(e, e.getHost()), r.score());
                })
                .filter(Objects::nonNull)
                .toList();
        return new Result(parsed, recommendations);
    }
}
