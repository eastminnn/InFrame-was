package com.InFrame.eval;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 추천 이유가 체험 정보에 근거하는지 판정한다 (LLM-as-a-judge).
 * 생성 모델과 다른 모델을 써서, 같은 모델이 자기 문장을 판정하지 않게 한다.
 */
@Component
@Profile("eval")
public class EvalFaithfulnessJudge {

    static final String SYSTEM_PROMPT = """
            체험 추천 서비스가 만든 추천 이유 문장이 체험 정보에 근거하는지 판정한다.
            - 문장의 사실 주장(활동 내용, 만드는 것, 장소, 시간, 가격, 인원, 대상, 자격, 효과)을 하나씩 그 체험의 정보와 대조한다.
            - 체험 정보에 적혀 있거나 정보에서 바로 알 수 있는 주장만 근거가 있다고 본다.
            - 사용자 질문의 상황과 연결하는 표현(예: "데이트로 함께하기 좋아요")은 체험 정보와 모순되지 않으면 허용한다.
            - 정보에 없는 사실이나 단정(예: 주차, 시설, 정보에 없는 효과)은 근거 없음으로 본다.
            - 근거 없는 주장이 하나라도 있으면 faithful 은 false 이고, unsupported 에 그 주장을 적는다. 모두 근거가 있으면 true 와 빈 목록.
            - 모든 항목의 id와 판정을 돌려준다.
            """;

    private final ChatClient chatClient;

    public EvalFaithfulnessJudge(ChatClient.Builder builder,
                                 @Value("${app.eval.judge-model:gpt-5.4-mini}") String model,
                                 @Value("${app.eval.judge-reasoning-effort:low}") String reasoningEffort) {
        // 추론을 켠 gpt-5 계열은 temperature 기본값(1)만 받는다. 지정하지 않으면 Spring AI 기본값 0.7이 나가 400 오류가 난다
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder().model(model).temperature(1.0);
        if (!reasoningEffort.isBlank()) {
            options.reasoningEffort(reasoningEffort);
        }
        this.chatClient = builder.defaultSystem(SYSTEM_PROMPT).defaultOptions(options.build()).build();
    }

    public record Item(Long id, String context, String reason) {
    }

    public record Verdict(boolean faithful, List<String> unsupported) {
    }

    record Verdicts(List<Entry> items) {
        record Entry(Long id, Boolean faithful, List<String> unsupported) {
        }
    }

    /** @return 체험 ID → 판정. 판정을 받지 못한 항목은 빠진다 */
    public Map<Long, Verdict> judge(String query, List<Item> items) {
        StringBuilder user = new StringBuilder("사용자 질문: ").append(query).append("\n\n");
        for (Item item : items) {
            user.append("[id=").append(item.id()).append("]\n체험 정보:\n").append(item.context().strip())
                    .append("\n추천 이유: ").append(item.reason()).append("\n\n");
        }
        Verdicts verdicts = chatClient.prompt().user(user.toString()).call().entity(Verdicts.class);
        Map<Long, Verdict> result = new HashMap<>();
        if (verdicts != null && verdicts.items() != null) {
            for (Verdicts.Entry e : verdicts.items()) {
                if (e.id() != null && e.faithful() != null) {
                    result.put(e.id(), new Verdict(e.faithful(), e.unsupported() == null ? List.of() : e.unsupported()));
                }
            }
        }
        return result;
    }
}
