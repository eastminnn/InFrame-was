package com.InFrame.domains.experience.recommend.rerank;

import com.InFrame.domains.experience.recommend.rerank.Reranker.Reranked;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LlmRerankerTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final LlmReranker reranker = new LlmReranker(ChatClient.builder(chatModel), "test-model", 20, "");

    // 검색 순서: 1, 2, 3, 4
    private final List<Candidate> candidates = List.of(
            new Candidate(1L, "도자기", 0.9), new Candidate(2L, "가죽", 0.8),
            new Candidate(3L, "요가", 0.7), new Candidate(4L, "커피", 0.6));

    @Test
    @DisplayName("관련도 순으로 정렬하고, 같으면 검색 순서를 따른다. 관련도 0과 응답에 없는 후보는 뺀다")
    void rerank() {
        respond("""
                {"items": [{"id": 1, "relevance": 1}, {"id": 2, "relevance": 0},
                           {"id": 3, "relevance": 2}, {"id": 99, "relevance": 2}]}
                """);

        List<Reranked> result = reranker.rerank("요가", candidates, 5);

        assertThat(result).extracting(Reranked::experienceId).containsExactly(3L, 1L);
        assertThat(result).extracting(Reranked::score).containsExactly(2.0, 1.0);
    }

    @Test
    @DisplayName("모두 관련 없으면 빈 결과")
    void noneRelevant() {
        respond("""
                {"items": [{"id": 1, "relevance": 0}, {"id": 2, "relevance": 0},
                           {"id": 3, "relevance": 0}, {"id": 4, "relevance": 0}]}
                """);

        assertThat(reranker.rerank("스쿠버다이빙", candidates, 5)).isEmpty();
    }

    @Test
    @DisplayName("topK 개까지만 돌려준다")
    void limit() {
        respond("""
                {"items": [{"id": 1, "relevance": 2}, {"id": 2, "relevance": 2},
                           {"id": 3, "relevance": 2}, {"id": 4, "relevance": 2}]}
                """);

        assertThat(reranker.rerank("체험", candidates, 2)).extracting(Reranked::experienceId).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("호출이 실패하면 검색 순서와 점수 그대로 topK 개")
    void fallback() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("timeout"));

        List<Reranked> result = reranker.rerank("도자기", candidates, 3);

        assertThat(result).extracting(Reranked::experienceId).containsExactly(1L, 2L, 3L);
        assertThat(result).extracting(Reranked::score).containsExactly(0.9, 0.8, 0.7);
    }

    private void respond(String json) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }
}
