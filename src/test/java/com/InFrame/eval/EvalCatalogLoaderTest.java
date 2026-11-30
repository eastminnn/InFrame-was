package com.InFrame.eval;

import com.InFrame.domains.experience.repository.ExperienceRepository;
import com.InFrame.domains.host.repository.HostRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

// 평가 데이터 적재기를 여러 번 실행해도 MySQL에 중복이 생기지 않는지 확인. 임베딩 호출은 막는다
@SpringBootTest
@ActiveProfiles({"local", "eval"})
class EvalCatalogLoaderTest {

    private static final int HOSTS = 29;
    private static final int EXPERIENCES = 72;

    @MockitoBean VectorStore vectorStore;
    @Autowired EvalCatalogLoader loader;
    @Autowired HostRepository hostRepository;
    @Autowired ExperienceRepository experienceRepository;

    @Test
    @DisplayName("두 번 적재해도 같은 체험 ID를 쓰고, 벡터 문서는 지운 뒤 72개를 다시 넣는다")
    @SuppressWarnings("unchecked")
    void loadTwice_noDuplicates() throws Exception {
        Map<String, Long> first = loader.load();
        clearInvocations(vectorStore);

        Map<String, Long> second = loader.load();

        assertThat(second).hasSize(EXPERIENCES).isEqualTo(first);
        assertThat(evalHostCount()).isEqualTo(HOSTS);
        assertThat(experienceRepository.findAllById(second.values())).hasSize(EXPERIENCES);

        ArgumentCaptor<List<Document>> added = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).delete("type == 'experience'");
        verify(vectorStore).add(added.capture());
        assertThat(added.getValue()).hasSize(EXPERIENCES);
        // 서비스와 같은 형식(ExperienceIndexer)으로 만든 문서: 첫 줄이 체험 제목
        assertThat(added.getValue()).allSatisfy(doc ->
                assertThat(doc.getText()).startsWith(doc.getMetadata().get("title") + "\n"));
    }

    private long evalHostCount() {
        return IntStream.rangeClosed(1, HOSTS)
                .mapToObj(i -> "99000000" + "%02d".formatted(i))
                .filter(hostRepository::existsByBusinessNumber)
                .count();
    }
}
