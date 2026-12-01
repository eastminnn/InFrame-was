package com.InFrame.domains.experience.recommend.query;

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

class LlmQueryParserTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final LlmQueryParser parser = new LlmQueryParser(ChatClient.builder(chatModel), "test-model");

    @Test
    @DisplayName("LLM이 돌려준 JSON을 검색어와 조건으로 바꾼다. 0 이하 값은 버린다")
    void parse() {
        respond("""
                {"searchText": "향초 만들기", "minPrice": 30000, "maxPrice": 39999,
                 "minDuration": null, "maxDuration": 0, "minCapacity": null}
                """);

        ParsedQuery parsed = parser.parse("3만원대 향초 만들기");

        assertThat(parsed).isEqualTo(new ParsedQuery("향초 만들기",
                new SearchConditions(30000, 39999, null, null, null)));
    }

    @Test
    @DisplayName("검색어가 비면 질문 전체로 검색한다")
    void blankSearchText() {
        respond("""
                {"searchText": "", "minPrice": null, "maxPrice": 20000,
                 "minDuration": null, "maxDuration": null, "minCapacity": null}
                """);

        assertThat(parser.parse("2만원 이하").searchText()).isEqualTo("2만원 이하");
    }

    @Test
    @DisplayName("호출이 실패하면 조건 없이 질문 전체로 검색한다")
    void fallback() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("timeout"));

        assertThat(parser.parse("도자기")).isEqualTo(ParsedQuery.plain("도자기"));
    }

    private void respond(String json) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }
}
