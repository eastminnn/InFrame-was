# 추천 검색 평가

AI 체험 추천의 검색 품질을 숫자로 재고, 바꾼 내용마다 결과를 남깁니다.

## 실행

```bash
export OPENAI_API_KEY=...   # 임베딩 API 호출에 필요
docker compose up -d mysql pgvector
./gradlew evalRun -Plabel=baseline
# 설정을 바꿔 비교할 때
./gradlew evalRun -Plabel=llm-parser -PevalArgs="--app.recommend.query-parser=llm"
```

- 평가 데이터를 로컬 MySQL과 pgvector에 넣고, 질문 30개를 실제 추천 로직으로 실행합니다.
- 리포트는 `build/eval/{label}-{시각}.md`에 남습니다.

## 구성

| 위치 | 내용 |
|---|---|
| `src/eval/resources/eval/catalog.json` | 호스트 29곳, 체험 72개 (합성 데이터) |
| `src/eval/resources/eval/queries.json` | 질문 30개와 정답. 체험 데이터를 보지 않은 별도 에이전트가 질문을 작성 |
| `src/eval/java/com/InFrame/eval` | 데이터 적재, 실행, 지표 계산, 리포트 |

평가 코드는 Gradle `eval` 소스셋이라 운영 jar에 들어가지 않습니다.

## 결과 기록

| 문서 | 내용 | nDCG@5 |
|---|---|---|
| [01-baseline.md](01-baseline.md) | 기존 추천 기능의 기준 점수 | 0.443 |
| [02-document-format.md](02-document-format.md) | 임베딩 문서를 체험 내용 중심으로 변경 | 0.501 |
| [03-metadata-filter.md](03-metadata-filter.md) | 가격, 시간, 인원 조건을 메타데이터 필터로 적용 | 0.591 |
| [04-hybrid-search.md](04-hybrid-search.md) | Lucene 키워드 검색 추가, 벡터 검색과 RRF로 합침 | 0.669 |
| [05-rerank.md](05-rerank.md) | LLM 리랭킹, 관련 없는 결과 제거 (오답 노출 3/3 → 0/3) | 0.782 |
| [06-reason.md](06-reason.md) | 추천 이유 생성과 근거 검증 (근거 일치 92.2%, 사람 검토 기준) | 0.794 |
