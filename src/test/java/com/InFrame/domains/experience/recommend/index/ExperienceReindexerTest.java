package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.recommend.index.ExperienceReindexer.IndexedDocument;
import com.InFrame.domains.experience.recommend.index.ExperienceReindexer.Plan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExperienceReindexerTest {

    @Test
    @DisplayName("최신 문서만 있는 체험은 건너뛰고, 문서가 없거나 예전 형식인 체험은 다시 인덱싱한다")
    void plan() {
        List<IndexedDocument> indexed = List.of(
                new IndexedDocument(1L, "2"),   // 최신
                new IndexedDocument(2L, null),  // 버전 기록 없음
                new IndexedDocument(3L, "1"),   // 예전 형식
                new IndexedDocument(4L, "2"),   // 최신과 예전 문서가 함께 있음
                new IndexedDocument(4L, "1"),
                new IndexedDocument(9L, "2"),   // MySQL에 없는 체험
                new IndexedDocument(null, "2")); // 체험 ID 없는 문서는 무시

        Plan plan = ExperienceReindexer.plan(indexed, List.of(1L, 2L, 3L, 4L, 5L), 2);

        assertThat(plan.toIndex()).containsExactly(2L, 3L, 4L, 5L);
        assertThat(plan.orphaned()).containsExactly(9L);
    }

    @Test
    @DisplayName("모두 최신이면 할 일이 없다")
    void nothingToDo() {
        Plan plan = ExperienceReindexer.plan(List.of(new IndexedDocument(1L, "2")), List.of(1L), 2);

        assertThat(plan.toIndex()).isEmpty();
        assertThat(plan.orphaned()).isEmpty();
    }
}
