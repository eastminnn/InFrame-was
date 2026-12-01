package com.InFrame.domains.experience.recommend.query;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * LLM에 질문을 보내 검색어와 조건을 JSON으로 받는다.
 * 호출이 실패하거나 응답을 읽지 못하면 조건 없이 질문 전체로 검색한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.recommend.query-parser", havingValue = "llm")
public class LlmQueryParser implements QueryParser {

    static final String SYSTEM_PROMPT = """
            체험 예약 서비스의 검색 질문에서 가격, 소요 시간, 인원 조건을 뽑는다.
            - searchText: 질문에서 가격, 시간, 인원 조건 표현을 뺀 나머지 검색어. 남는 내용이 없으면 빈 문자열
            - minPrice, maxPrice: 1인 가격(원). "N만원대"는 N만원 이상 N+1만원 미만
            - minDuration, maxDuration: 소요 시간(시간, 정수). "반나절"은 4시간
            - minCapacity: 함께 예약하려는 인원 수
            - 질문에 없는 조건은 null. 질문에 없는 조건을 추측해서 넣지 않는다
            """;

    private final ChatClient chatClient;

    public LlmQueryParser(ChatClient.Builder builder,
                          @Value("${app.recommend.llm-model:gpt-4.1-mini}") String model) {
        this.chatClient = builder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultOptions(OpenAiChatOptions.builder().model(model).temperature(0.0).build())
                .build();
    }

    record Extracted(String searchText, Integer minPrice, Integer maxPrice,
                     Integer minDuration, Integer maxDuration, Integer minCapacity) {
    }

    @Override
    public ParsedQuery parse(String query) {
        try {
            Extracted e = chatClient.prompt().user(query).call().entity(Extracted.class);
            if (e == null) {
                return ParsedQuery.plain(query);
            }
            SearchConditions conditions = new SearchConditions(
                    positive(e.minPrice()), positive(e.maxPrice()),
                    positive(e.minDuration()), positive(e.maxDuration()), positive(e.minCapacity()));
            String text = e.searchText() == null || e.searchText().isBlank() ? query : e.searchText().trim();
            return new ParsedQuery(text, conditions);
        } catch (Exception ex) {
            log.warn("질문 조건 추출 실패, 조건 없이 검색합니다: {}", ex.getMessage());
            return ParsedQuery.plain(query);
        }
    }

    // 0 이하는 조건으로 보지 않는다
    private static Integer positive(Integer value) {
        return value == null || value <= 0 ? null : value;
    }
}
