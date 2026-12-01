package com.InFrame.eval;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.recommend.index.ExperienceIndexer;
import com.InFrame.domains.experience.recommend.index.ExperienceKeywordIndex;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import com.InFrame.domains.host.entity.Host;
import com.InFrame.domains.host.repository.HostRepository;
import com.InFrame.domains.user.entity.Role;
import com.InFrame.domains.user.entity.User;
import com.InFrame.domains.user.repository.UserRepository;
import com.InFrame.eval.EvalCatalog.ExperienceSeed;
import com.InFrame.eval.EvalCatalog.HostSeed;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * eval 프로필로 실행하면 평가용 합성 체험을 MySQL과 pgvector에 넣는다.
 * 실행: ./gradlew bootRun --args='--spring.profiles.active=local,eval'  (OPENAI_API_KEY 필요)
 * MySQL은 이미 있으면 건너뛰고, pgvector의 체험 문서는 모두 지운 뒤 평가 데이터만 다시 넣는다.
 */
@Slf4j
@Component
@Profile("eval")
@Order(1) // 평가 러너(EvalRunner)보다 먼저 실행
public class EvalCatalogLoader implements ApplicationRunner {

    private static final String CATALOG_PATH = "eval/catalog.json";

    private final ObjectMapper objectMapper;
    private final UserRepository userRepository;
    private final HostRepository hostRepository;
    private final ExperienceRepository experienceRepository;
    private final ExperienceIndexer experienceIndexer;
    private final VectorStore vectorStore;
    private final ExperienceKeywordIndex keywordIndex;
    private final TransactionTemplate transactionTemplate;

    private EvalCatalog catalog;
    private Map<String, Long> experienceIds;

    public EvalCatalogLoader(ObjectMapper objectMapper, UserRepository userRepository,
                             HostRepository hostRepository, ExperienceRepository experienceRepository,
                             ExperienceIndexer experienceIndexer, VectorStore vectorStore,
                             ExperienceKeywordIndex keywordIndex, PlatformTransactionManager transactionManager) {
        this.objectMapper = objectMapper;
        this.userRepository = userRepository;
        this.hostRepository = hostRepository;
        this.experienceRepository = experienceRepository;
        this.experienceIndexer = experienceIndexer;
        this.vectorStore = vectorStore;
        this.keywordIndex = keywordIndex;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        load();
    }

    /** @return 체험 키(e01 등) → MySQL 체험 ID */
    public Map<String, Long> load() throws IOException {
        catalog = readCatalog();

        // 1. MySQL: 호스트(사업자 번호)와 체험(호스트 + 제목)이 이미 있으면 그대로 쓴다
        experienceIds = transactionTemplate.execute(status -> saveCatalog(catalog));

        // 2. pgvector와 키워드 색인: 평가 데이터만 다시 넣는다. 평가가 다른 체험의 영향을 받지 않게 하기 위함
        List<Experience> experiences = transactionTemplate.execute(status ->
                experienceRepository.findAllByIdWithHost(new ArrayList<>(experienceIds.values())));
        List<Document> documents = experiences.stream().map(experienceIndexer::toDocument).toList();
        vectorStore.delete("type == 'experience'");
        vectorStore.add(documents);
        keywordIndex.rebuild(experiences);

        log.info("[EVAL] 평가 데이터 적재 완료: 호스트 {}개, 체험 {}개, 벡터 문서 {}개, 키워드 색인 {}개",
                catalog.hosts().size(), experienceIds.size(), documents.size(), experiences.size());
        return experienceIds;
    }

    public EvalCatalog catalog() {
        return catalog;
    }

    /** 마지막 load() 결과. 체험 키(e01 등) → MySQL 체험 ID */
    public Map<String, Long> experienceIds() {
        return experienceIds;
    }

    private EvalCatalog readCatalog() throws IOException {
        try (InputStream in = new ClassPathResource(CATALOG_PATH).getInputStream()) {
            return objectMapper.readValue(in, EvalCatalog.class);
        }
    }

    private Map<String, Long> saveCatalog(EvalCatalog catalog) {
        Map<String, Long> experienceIds = new LinkedHashMap<>();
        for (HostSeed hostSeed : catalog.hosts()) {
            Host host = hostRepository.findByBusinessNumber(hostSeed.businessNumber())
                    .orElseGet(() -> createHost(hostSeed));
            for (ExperienceSeed seed : hostSeed.experiences()) {
                Experience experience = experienceRepository.findByHostAndTitle(host, seed.title())
                        .orElseGet(() -> experienceRepository.save(seed.toEntity(host)));
                experienceIds.put(seed.key(), experience.getId());
            }
        }
        return experienceIds;
    }

    private Host createHost(HostSeed seed) {
        User user = userRepository.save(User.builder()
                .email(seed.email())
                .password("eval-no-login")
                .nickname("eval-" + seed.key())
                .name(seed.businessName())
                .role(Role.HOST)
                .build());
        return hostRepository.save(seed.toEntity(user));
    }
}
