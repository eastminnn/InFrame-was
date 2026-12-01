package com.InFrame.domains.experience.recommend.query;

// 질문에서 검색어와 가격, 시간, 인원 조건을 나눈다. 구현은 app.recommend.query-parser 로 고른다
public interface QueryParser {

    ParsedQuery parse(String query);
}
