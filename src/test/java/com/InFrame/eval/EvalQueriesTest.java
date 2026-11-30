package com.InFrame.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// 평가 질문의 정답이 실제 체험 데이터에 있는 키를 가리키는지 확인
class EvalQueriesTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("평가 질문 30개의 정답 키는 모두 catalog.json 에 있고, 점수는 1 또는 2다")
    void relevantKeysExistInCatalog() throws IOException {
        Set<String> catalogKeys = new HashSet<>();
        for (JsonNode host : read("eval/catalog.json").get("hosts")) {
            host.get("experiences").forEach(e -> catalogKeys.add(e.get("key").asText()));
        }

        JsonNode queries = read("eval/queries.json").get("queries");
        assertThat(queries).hasSize(30);
        for (JsonNode query : queries) {
            query.get("relevant").fields().forEachRemaining(entry -> {
                assertThat(catalogKeys).as(query.get("id").asText()).contains(entry.getKey());
                assertThat(entry.getValue().asInt()).isIn(1, 2);
            });
        }
    }

    private JsonNode read(String path) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return objectMapper.readTree(in);
        }
    }
}
