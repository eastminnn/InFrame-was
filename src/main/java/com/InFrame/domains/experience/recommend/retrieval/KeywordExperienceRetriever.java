package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.index.ExperienceKeywordIndex;
import com.InFrame.domains.experience.recommend.query.ParsedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

// Lucene BM25 키워드 검색. 가격, 시간, 인원 조건은 색인의 숫자 필드로 거른다
@Component
@RequiredArgsConstructor
public class KeywordExperienceRetriever implements ExperienceRetriever {

    private final ExperienceKeywordIndex keywordIndex;

    @Override
    public List<Retrieved> retrieve(ParsedQuery query, int topK) {
        return keywordIndex.search(query.searchText(), query.conditions(), topK).stream()
                .map(hit -> new Retrieved(hit.experienceId(), hit.score()))
                .toList();
    }
}
