package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.recommend.query.SearchConditions;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.ko.KoreanAnalyzer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 체험 키워드 검색 색인. Lucene BM25 + 한국어 형태소 분석기(Nori)로 조사와 어미를 떼고 단어를 비교한다.
 * 색인은 서버 메모리에 있고, 서버 시작 시 MySQL 체험으로 다시 만든다.
 * 서버가 여러 대면 체험 등록은 등록을 처리한 서버의 색인에만 바로 반영된다.
 */
@Slf4j
@Component
public class ExperienceKeywordIndex {

    private static final String ID = "experienceId";
    private static final String CONTENT = "content";
    private static final String PRICE = "price";
    private static final String DURATION = "durationInHours";
    private static final String CAPACITY = "maxCapacityPerSlot";

    private final ExperienceRepository experienceRepository;
    private final Analyzer analyzer = new KoreanAnalyzer();
    private final IndexWriter writer;
    private final SearcherManager searcherManager;

    /** @param score BM25 점수 */
    public record Hit(Long experienceId, double score) {
    }

    public ExperienceKeywordIndex(ExperienceRepository experienceRepository) throws IOException {
        this.experienceRepository = experienceRepository;
        this.writer = new IndexWriter(new ByteBuffersDirectory(), new IndexWriterConfig(analyzer));
        this.writer.commit();
        this.searcherManager = new SearcherManager(writer, null);
    }

    @EventListener(ApplicationStartedEvent.class)
    public void onApplicationStarted() {
        try {
            rebuild(experienceRepository.findAll());
        } catch (Exception e) {
            // 키워드 색인이 없어도 벡터 검색은 동작하므로 서버는 띄운다
            log.error("[KEYWORD] 키워드 색인 생성 실패", e);
        }
    }

    // 색인을 비우고 주어진 체험으로 다시 만든다
    public synchronized void rebuild(List<Experience> experiences) {
        try {
            writer.deleteAll();
            for (Experience experience : experiences) {
                writer.addDocument(toLuceneDocument(experience));
            }
            commit();
            log.info("[KEYWORD] 키워드 색인 생성: 체험 {}개", experiences.size());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // 체험 하나를 추가하거나 갱신한다
    public synchronized void index(Experience experience) {
        try {
            writer.updateDocument(new Term(ID, experience.getId().toString()), toLuceneDocument(experience));
            commit();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<Hit> search(String text, SearchConditions conditions, int topK) {
        Set<String> terms = analyze(text);
        if (terms.isEmpty()) {
            return List.of();
        }

        // 질문의 단어 중 하나라도 있으면 후보. 많이, 드물게 겹칠수록 점수가 높다 (BM25)
        BooleanQuery.Builder words = new BooleanQuery.Builder();
        terms.forEach(term -> words.add(new TermQuery(new Term(CONTENT, term)), Occur.SHOULD));
        BooleanQuery.Builder query = new BooleanQuery.Builder().add(words.build(), Occur.MUST);
        filters(conditions).forEach(filter -> query.add(filter, Occur.FILTER));

        try {
            IndexSearcher searcher = searcherManager.acquire();
            try {
                List<Hit> hits = new ArrayList<>();
                for (ScoreDoc scoreDoc : searcher.search(query.build(), topK).scoreDocs) {
                    String id = searcher.storedFields().document(scoreDoc.doc).get(ID);
                    hits.add(new Hit(Long.valueOf(id), scoreDoc.score));
                }
                return hits;
            } finally {
                searcherManager.release(searcher);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // 형태소 분석 결과. 조사, 어미 등은 Nori 기본 설정으로 빠진다
    Set<String> analyze(String text) {
        Set<String> terms = new LinkedHashSet<>();
        try (TokenStream stream = analyzer.tokenStream(CONTENT, text)) {
            CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
            stream.reset();
            while (stream.incrementToken()) {
                terms.add(term.toString());
            }
            stream.end();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return terms;
    }

    private static List<Query> filters(SearchConditions c) {
        List<Query> filters = new ArrayList<>();
        if (c.minPrice() != null || c.maxPrice() != null) {
            filters.add(IntPoint.newRangeQuery(PRICE, orMin(c.minPrice()), orMax(c.maxPrice())));
        }
        if (c.minDuration() != null || c.maxDuration() != null) {
            filters.add(IntPoint.newRangeQuery(DURATION, orMin(c.minDuration()), orMax(c.maxDuration())));
        }
        if (c.minCapacity() != null) {
            filters.add(IntPoint.newRangeQuery(CAPACITY, c.minCapacity(), Integer.MAX_VALUE));
        }
        return filters;
    }

    private static Document toLuceneDocument(Experience experience) {
        Document doc = new Document();
        doc.add(new StringField(ID, experience.getId().toString(), Field.Store.YES));
        // 벡터 문서와 같은 내용을 색인한다
        doc.add(new TextField(CONTENT, ExperienceIndexer.content(experience), Field.Store.NO));
        doc.add(new IntPoint(PRICE, experience.getPrice()));
        doc.add(new IntPoint(DURATION, experience.getDurationInHours()));
        doc.add(new IntPoint(CAPACITY, experience.getMaxCapacityPerSlot()));
        return doc;
    }

    private void commit() throws IOException {
        writer.commit();
        searcherManager.maybeRefreshBlocking();
    }

    private static int orMin(Integer value) {
        return value == null ? Integer.MIN_VALUE : value;
    }

    private static int orMax(Integer value) {
        return value == null ? Integer.MAX_VALUE : value;
    }

    @PreDestroy
    public void close() throws IOException {
        searcherManager.close();
        writer.close();
    }
}
