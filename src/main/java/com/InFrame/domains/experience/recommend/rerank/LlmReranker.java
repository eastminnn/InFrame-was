package com.InFrame.domains.experience.recommend.rerank;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * LLM이 질문과 후보를 함께 읽고 관련도(0~2)를 매긴다.
 * 관련도 순으로 정렬하고(같으면 검색 순서), 관련도 0은 뺀다. 모두 0이면 빈 결과다.
 * 호출이 실패하면 검색 순서대로 돌려준다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.recommend.reranker", havingValue = "llm")
public class LlmReranker implements Reranker {

    static final String SYSTEM_PROMPT = """
            체험 예약 서비스의 검색 결과를 평가한다. 사용자 질문과 후보 체험 목록을 보고, 후보마다 질문에 대한 관련도를 매긴다.
            - 2: 질문이 찾는 체험에 잘 맞는다
            - 1: 관련은 있지만 질문이 찾는 것과 조금 다르다
            - 0: 질문과 관련이 없다
            질문이 찾는 체험이 목록에 없으면 모든 후보에 0을 매긴다. 모든 후보의 id와 관련도를 돌려준다.
            """;

    private final ChatClient chatClient;
    private final int maxCandidates;

    public LlmReranker(ChatClient.Builder builder,
                       @Value("${app.recommend.rerank-model:gpt-4.1-mini}") String model,
                       @Value("${app.recommend.rerank-candidates:20}") int candidates,
                       @Value("${app.recommend.rerank-reasoning-effort:}") String reasoningEffort) {
        this.maxCandidates = candidates;
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder().model(model).temperature(0.0);
        // 추론 모델(gpt-5 계열)은 추론 단계가 길수록 느려진다. 리랭크는 "none"으로 충분한지 평가로 확인한다
        if (!reasoningEffort.isBlank()) {
            options.reasoningEffort(reasoningEffort);
        }
        this.chatClient = builder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultOptions(options.build())
                .build();
    }

    record Scores(List<Item> items) {
        record Item(Long id, Integer relevance) {
        }
    }

    @Override
    public int candidateCount(int topK) {
        return Math.max(topK, maxCandidates);
    }

    @Override
    public List<Reranked> rerank(String query, List<Candidate> candidates, int topK) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> relevance;
        try {
            relevance = score(query, candidates);
        } catch (Exception e) {
            log.warn("리랭크 실패, 검색 순서대로 돌려줍니다: {}", e.getMessage());
            return candidates.stream().limit(topK).map(c -> new Reranked(c.experienceId(), c.score())).toList();
        }

        // 관련도가 같으면 검색 순서를 유지한다. 응답에 없는 후보는 관련도 0으로 본다
        return IntStream.range(0, candidates.size()).boxed()
                .sorted(Comparator.<Integer>comparingInt(i -> -relevance.getOrDefault(candidates.get(i).experienceId(), 0))
                        .thenComparingInt(i -> i))
                .map(candidates::get)
                .filter(c -> relevance.getOrDefault(c.experienceId(), 0) > 0)
                .limit(topK)
                .map(c -> new Reranked(c.experienceId(), relevance.get(c.experienceId())))
                .toList();
    }

    private Map<Long, Integer> score(String query, List<Candidate> candidates) {
        StringBuilder user = new StringBuilder("질문: ").append(query).append("\n\n후보:\n");
        for (Candidate c : candidates) {
            user.append("[id=").append(c.experienceId()).append("]\n").append(c.content().strip()).append("\n\n");
        }
        Scores scores = chatClient.prompt().user(user.toString()).call().entity(Scores.class);
        if (scores == null || scores.items() == null) {
            throw new IllegalStateException("리랭크 응답이 비어 있습니다");
        }
        Map<Long, Integer> relevance = new HashMap<>();
        for (Scores.Item item : scores.items()) {
            if (item.id() != null && item.relevance() != null) {
                relevance.put(item.id(), Math.max(0, Math.min(2, item.relevance())));
            }
        }
        return relevance;
    }
}
