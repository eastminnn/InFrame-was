package com.InFrame.domains.experience.recommend.query;

/**
 * @param searchText 벡터 검색에 쓸 글. 조건 표현을 뺀 나머지
 * @param conditions 메타데이터 필터로 적용할 조건
 */
public record ParsedQuery(String searchText, SearchConditions conditions) {

    // 조건 없이 질문 전체로 검색
    public static ParsedQuery plain(String query) {
        return new ParsedQuery(query, SearchConditions.NONE);
    }

    public String describe() {
        return "검색어 \"" + searchText + "\", " + conditions.describe();
    }
}
