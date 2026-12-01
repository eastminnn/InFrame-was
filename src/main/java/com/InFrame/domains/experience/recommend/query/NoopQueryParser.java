package com.InFrame.domains.experience.recommend.query;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// 조건을 뽑지 않고 질문 전체로 검색 (비교 기준)
@Component
@ConditionalOnProperty(name = "app.recommend.query-parser", havingValue = "none")
public class NoopQueryParser implements QueryParser {

    @Override
    public ParsedQuery parse(String query) {
        return ParsedQuery.plain(query);
    }
}
