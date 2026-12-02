package com.InFrame.domains.experience.recommend.reason;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 추천된 체험들의 이유를 LLM 호출 한 번으로 만든다. 근거는 각 체험의 정보만 쓰게 한다.
 * 호출이 실패하면 이유 없이 추천 목록만 나간다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.recommend.reason", havingValue = "llm")
public class LlmReasonGenerator implements ReasonGenerator {

    static final String SYSTEM_PROMPT = """
            체험 예약 서비스에서 사용자 질문에 맞춰 추천된 체험마다, 이 질문에 왜 맞는지 설명하는 문장을 쓴다.
            - 체험마다 한 문장, 60자 이내, "~해요" 체로 쓴다.
            - 그 체험의 정보에 적힌 내용만 근거로 쓴다. 정보에 없는 장소, 일정, 시설, 효과, 분위기, 대상을 지어내지 않는다.
            - 질문의 상황이나 목적과 체험 정보를 연결한다.
            - 모든 체험의 id와 이유를 돌려준다.
            """;

    private final ChatClient chatClient;

    public LlmReasonGenerator(ChatClient.Builder builder,
                              @Value("${app.recommend.reason-model:gpt-5.4-nano}") String model,
                              @Value("${app.recommend.reason-reasoning-effort:}") String reasoningEffort) {
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder().model(model).temperature(0.0);
        if (!reasoningEffort.isBlank()) {
            options.reasoningEffort(reasoningEffort);
        }
        this.chatClient = builder.defaultSystem(SYSTEM_PROMPT).defaultOptions(options.build()).build();
    }

    record Reasons(List<Item> items) {
        record Item(Long id, String reason) {
        }
    }

    @Override
    public Map<Long, String> generate(String query, List<ReasonTarget> targets) {
        if (targets.isEmpty()) {
            return Map.of();
        }
        StringBuilder user = new StringBuilder("질문: ").append(query).append("\n\n추천된 체험:\n");
        for (ReasonTarget t : targets) {
            user.append("[id=").append(t.experienceId()).append("]\n").append(t.context().strip()).append("\n\n");
        }
        try {
            Reasons reasons = chatClient.prompt().user(user.toString()).call().entity(Reasons.class);
            if (reasons == null || reasons.items() == null) {
                return Map.of();
            }
            // 요청하지 않은 id나 빈 문장은 버린다
            Set<Long> requested = targets.stream().map(ReasonTarget::experienceId).collect(Collectors.toSet());
            Map<Long, String> result = new HashMap<>();
            for (Reasons.Item item : reasons.items()) {
                if (item.id() != null && requested.contains(item.id()) && item.reason() != null && !item.reason().isBlank()) {
                    result.put(item.id(), item.reason().strip());
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("추천 이유 생성 실패, 이유 없이 돌려줍니다: {}", e.getMessage());
            return Map.of();
        }
    }
}
