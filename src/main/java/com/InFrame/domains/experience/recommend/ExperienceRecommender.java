package com.InFrame.domains.experience.recommend;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.recommend.index.ExperienceIndexer;
import com.InFrame.domains.experience.recommend.query.ParsedQuery;
import com.InFrame.domains.experience.recommend.query.QueryParser;
import com.InFrame.domains.experience.recommend.reason.ReasonGenerator;
import com.InFrame.domains.experience.recommend.reason.ReasonGenerator.ReasonTarget;
import com.InFrame.domains.experience.recommend.rerank.Candidate;
import com.InFrame.domains.experience.recommend.rerank.Reranker;
import com.InFrame.domains.experience.recommend.rerank.Reranker.Reranked;
import com.InFrame.domains.experience.recommend.retrieval.ExperienceRetriever;
import com.InFrame.domains.experience.recommend.retrieval.ExperienceRetriever.Retrieved;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import com.InFrame.domains.experience.resdto.ExperienceResponseDto;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// AI 체험 추천: 조건 추출 → 검색 → MySQL 조회 → 리랭크 → 추천 이유 생성
@Component
public class ExperienceRecommender {

    // 한 번에 추천할 수 있는 최대 개수. 리랭크와 이유 생성의 LLM 입력 크기를 제한한다
    public static final int MAX_TOP_K = 10;

    private final QueryParser queryParser;
    private final ExperienceRetriever retriever;
    private final Reranker reranker;
    private final ReasonGenerator reasonGenerator;
    private final ExperienceRepository experienceRepository;
    private final TransactionTemplate readOnlyTransaction;

    public ExperienceRecommender(QueryParser queryParser, ExperienceRetriever retriever, Reranker reranker,
                                 ReasonGenerator reasonGenerator, ExperienceRepository experienceRepository,
                                 PlatformTransactionManager transactionManager) {
        this.queryParser = queryParser;
        this.retriever = retriever;
        this.reranker = reranker;
        this.reasonGenerator = reasonGenerator;
        this.experienceRepository = experienceRepository;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    /**
     * @param score   마지막 단계의 점수 (평가 리포트용). 리랭크를 하면 관련도, 아니면 검색 점수
     * @param reason  추천 이유. 만들지 않았거나 실패하면 null
     * @param context 추천 이유의 근거로 준 체험 정보 (평가의 근거 검증용)
     */
    public record Recommendation(ExperienceResponseDto experience, double score, String reason, String context) {
    }

    /** @param parsed 질문에서 뽑은 검색어와 조건 (평가 리포트용) */
    public record Result(ParsedQuery parsed, List<Recommendation> recommendations) {
    }

    // 평가 리포트에 기록할 검색 방식 이름
    public String retrieverName() {
        return retriever.getClass().getSimpleName() + ", 조건 추출 " + queryParser.getClass().getSimpleName()
                + ", 리랭크 " + reranker.getClass().getSimpleName()
                + ", 추천 이유 " + reasonGenerator.getClass().getSimpleName();
    }

    public List<Recommendation> recommend(String query, int topK) {
        return recommendWithDetail(query, topK).recommendations();
    }

    public Result recommendWithDetail(String query, int requestedTopK) {
        int topK = Math.max(1, Math.min(requestedTopK, MAX_TOP_K));

        // 1. 질문에서 검색어와 조건 나누기
        ParsedQuery parsed = queryParser.parse(query);

        // 2. 검색. 리랭크를 하면 후보를 더 많이 받는다
        List<Retrieved> retrieved = retriever.retrieve(parsed, reranker.candidateCount(topK));
        if (retrieved.isEmpty()) {
            return new Result(parsed, List.of());
        }

        // 3. MySQL 조회와 응답 변환만 트랜잭션 안에서 한다. LLM 호출 동안 DB 커넥션을 붙잡지 않기 위함
        Map<Long, Loaded> loaded = readOnlyTransaction.execute(status -> load(retrieved));
        List<Candidate> candidates = retrieved.stream()
                .filter(r -> loaded.containsKey(r.experienceId()))
                .map(r -> new Candidate(r.experienceId(), loaded.get(r.experienceId()).rerankContent(), r.score()))
                .toList();

        // 4. 리랭크: 질문 원문으로 후보를 다시 평가해 순서를 정하고 관련 없는 후보를 뺀다
        List<Reranked> reranked = reranker.rerank(query, candidates, topK);

        // 5. 추천 이유: 최종 체험의 정보만 근거로 쓴다
        Map<Long, String> reasons = reasonGenerator.generate(query, reranked.stream()
                .map(r -> new ReasonTarget(r.experienceId(), loaded.get(r.experienceId()).reasonContext()))
                .toList());

        List<Recommendation> recommendations = reranked.stream()
                .map(r -> {
                    Loaded l = loaded.get(r.experienceId());
                    return new Recommendation(l.dto(), r.score(), reasons.get(r.experienceId()), l.reasonContext());
                })
                .toList();
        return new Result(parsed, recommendations);
    }

    private record Loaded(ExperienceResponseDto dto, String rerankContent, String reasonContext) {
    }

    // ID 목록으로 체험 정보 일괄 조회. MySQL에 없는 체험(삭제 등)은 빠진다
    private Map<Long, Loaded> load(List<Retrieved> retrieved) {
        List<Long> ids = retrieved.stream().map(Retrieved::experienceId).distinct().toList();
        Map<Long, Loaded> loaded = new HashMap<>();
        for (Experience e : experienceRepository.findAllByIdWithHost(ids)) {
            loaded.put(e.getId(), new Loaded(ExperienceResponseDto.from(e, e.getHost()), rerankContent(e), reasonContext(e)));
        }
        return loaded;
    }

    // 추천 이유의 근거: 리랭커가 읽은 설명에 호스트 이름과 위치를 붙인다
    private static String reasonContext(Experience e) {
        return rerankContent(e) + "호스트 " + e.getHost().getBusinessName() + ", 위치 " + e.getHost().getAddressBase() + "\n";
    }

    // 리랭커가 읽을 설명: 검색 문서 내용에 가격, 시간, 인원을 붙인다
    private static String rerankContent(Experience e) {
        return ExperienceIndexer.content(e)
                + "가격 " + e.getPrice() + "원, " + e.getDurationInHours() + "시간, 최대 " + e.getMaxCapacityPerSlot() + "명\n";
    }
}
