package com.InFrame.domains.experience.recommend.reason;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

// 추천 이유를 만들지 않는다
@Component
@ConditionalOnProperty(name = "app.recommend.reason", havingValue = "none")
public class NoopReasonGenerator implements ReasonGenerator {

    @Override
    public Map<Long, String> generate(String query, List<ReasonTarget> targets) {
        return Map.of();
    }
}
