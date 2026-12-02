package com.InFrame.domains.experience.recommend.reason;

import com.InFrame.domains.experience.recommend.reason.ReasonGenerator.ReasonTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmReasonGeneratorTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final LlmReasonGenerator generator = new LlmReasonGenerator(ChatClient.builder(chatModel), "test-model", "");

    private final List<ReasonTarget> targets = List.of(
            new ReasonTarget(1L, "커플 머그컵 핸드빌딩 클래스"), new ReasonTarget(2L, "커플 은반지 만들기"));

    @Test
    @DisplayName("요청한 체험의 이유만 받는다. 요청하지 않은 id와 빈 문장은 버린다")
    void generate() {
        respond("""
                {"items": [{"id": 1, "reason": " 둘이 각자 머그컵을 만들어요 "}, {"id": 2, "reason": ""},
                           {"id": 99, "reason": "요청하지 않은 체험"}]}
                """);

        Map<Long, String> reasons = generator.generate("커플 데이트", targets);

        assertThat(reasons).containsExactly(Map.entry(1L, "둘이 각자 머그컵을 만들어요"));
    }

    @Test
    @DisplayName("호출이 실패하면 빈 결과 (추천 목록은 이유 없이 나간다)")
    void fallback() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("timeout"));

        assertThat(generator.generate("커플 데이트", targets)).isEmpty();
    }

    @Test
    @DisplayName("추천된 체험이 없으면 LLM을 부르지 않는다")
    void empty() {
        assertThat(generator.generate("스쿠버다이빙", List.of())).isEmpty();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    private void respond(String json) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }
}
