# 사람 중심 로컬 체험 예약 서비스, in경산

<img width="100%" alt="in경산 메인 화면" src="https://github.com/user-attachments/assets/b766971e-0ec1-44c9-944a-1b5d1cd95463" />

경산의 장인, 청년 사업가, 골목 상인, 예술가가 여는 체험을 찾고 예약하는 서비스입니다. 3인 팀 프로젝트(백엔드 1, 프론트엔드 2)에서 백엔드를 맡았고, 이후 백엔드를 혼자 리팩토링했습니다. AI 추천은 평가 체계를 세워 검색 품질을 개선했고, 예약과 좋아요는 동시성 문제를 고쳤습니다.

## 리팩토링 결과

| 주제 | 무엇을 했나 | 결과 |
|---|---|---|
| [AI 추천 검색](#1-ai-추천-검색) | 평가셋을 만들고 검색 단계를 하나씩 개선 | nDCG@5 **0.443 → 0.794** |
| | 맞는 체험이 없는 질문 걸러내기 | 오답 노출 **3/3 → 0/3** |
| | 근거 기반 추천 이유 생성과 검증 | 근거 일치 **92.2%** (사람 검토) |
| [중복 예약](#같은-시간대-중복-예약) | 체험 행 비관적 락, 락 대기 상한 | 100명 동시 예약 중복 **9건 → 0건** |
| [좋아요 동시 클릭](#좋아요-동시-클릭) | 유니크 제약, 데드락 원인 분석과 재시도 | 500 응답 **9건 → 0건** |
| [그 밖의 수정](#3-그-밖의-수정) | 권한 상승, 토큰 노출, 잘못된 500 응답 등 | PR 6개 |

## 서비스 아키텍처

```mermaid
flowchart LR
    U([사용자]) --> FE[프론트엔드<br>React]
    FE -->|REST API| BE

    subgraph EC2[AWS EC2]
        BE[Spring Boot<br>Docker]
        LU[(Lucene 키워드 색인<br>서버 메모리)]
        BE --- LU
    end

    subgraph RDS[AWS RDS]
        MY[(MySQL<br>회원, 호스트, 체험, 예약)]
        PG[(PostgreSQL + pgvector<br>체험 임베딩)]
    end

    BE --> MY
    BE --> PG
    BE --> S3[(AWS S3<br>이미지)]
    BE --> AI[OpenAI API<br>임베딩, 리랭크, 추천 이유]
    BE --> OA[카카오, 네이버<br>OAuth 로그인]
```

- **데이터베이스 분리:** 서비스 데이터는 MySQL, 검색용 임베딩은 pgvector에 둡니다. 둘은 체험 ID로 연결되고, 체험 문서는 서버가 뜰 때 MySQL 기준으로 맞춥니다.
- **키워드 색인:** Lucene 색인은 서버 메모리에 있고 서버가 뜰 때 MySQL 체험으로 만듭니다.
- **외부 API:** OpenAI 호출에는 시간 제한(연결 3초, 응답 20초)과 실패 시 대체 동작이 있습니다.

## 1. AI 추천 검색

"여자친구랑 주말에 갈만한 데이트 코스"처럼 문장으로 물으면 체험을 추천하는 기능입니다. 리팩토링 전에는 체험 정보를 임베딩해 가까운 5개를 돌려주는 벡터 검색이 전부였고, 잘 되는지 확인한 근거가 없었습니다.

> 과정을 코드와 함께 자세히 쓴 글: [벡터 검색에서 LLM 리랭크까지](https://velog.io/@eastminn/project-6)

<img width="100%" alt="기존 추천과 개선 후 추천 비교" src="docs/images/rag-before-after.png" />

평가 질문 30개 중 두 개의 실제 결과입니다. 전체 결과는 아래 [단계별 결과](#단계별-결과)에 있습니다.

### 측정부터 했습니다

고치기 전에 평가 도구를 먼저 만들었습니다 ([#21](https://github.com/eastminnn/InFrame-was/pull/21), [#23](https://github.com/eastminnn/InFrame-was/pull/23)).

| 항목 | 내용 |
|---|---|
| 데이터 | 경산 호스트 29곳, 체험 72개 (합성) |
| 질문 | 30개. 분야를 바로 말함, 분위기나 목적, 가격과 시간과 인원 조건, 고유한 단어, 맞는 체험 없음 |
| 정답 | 질문마다 꼭 나와야 하는 체험(2점)과 나와도 되는 체험(1점) |
| 질문 작성 | 체험 데이터를 본 적 없는 별도 에이전트가 작성. 데이터의 단어를 그대로 쓰면 점수가 부풀기 때문 |
| 지표 | nDCG, MRR, Hit, Recall, Precision (@5), 오답 노출률, 응답 시간 |
| 실행 | `./gradlew evalRun -Plabel=이름`. 평가 코드는 별도 소스셋이라 운영 jar에 들어가지 않음 ([#33](https://github.com/eastminnn/InFrame-was/pull/33)) |

### 단계별 결과

<img width="100%" alt="단계별 검색 정확도와 응답 시간" src="docs/images/rag-progress.png" />

| 단계 | 바꾼 것 | nDCG@5 | 오답 노출 | 평균 응답 | 기록 |
|---|---|---|---|---|---|
| 기준 | 벡터 검색 | 0.443 | 3/3 | 0.2초 | [평가](docs/eval/01-baseline.md) |
| 문서 형식 | 임베딩할 글을 체험 내용 중심으로 | 0.501 | 3/3 | 0.2초 | [평가](docs/eval/02-document-format.md), [#27](https://github.com/eastminnn/InFrame-was/pull/27) |
| 조건 필터 | "2만원 이하" 같은 조건을 메타데이터 필터로 | 0.591 | 3/3 | 0.2초 | [평가](docs/eval/03-metadata-filter.md), [#29](https://github.com/eastminnn/InFrame-was/pull/29) |
| 하이브리드 | Lucene 키워드 검색 추가, 벡터 검색과 RRF로 합침 | 0.669 | 3/3 | 0.2초 | [평가](docs/eval/04-hybrid-search.md), [#35](https://github.com/eastminnn/InFrame-was/pull/35) |
| 리랭크 | 후보 20개를 LLM이 다시 평가, 관련 없으면 제거 | 0.782 | **0/3** | 3.1초 | [평가](docs/eval/05-rerank.md), [#37](https://github.com/eastminnn/InFrame-was/pull/37) |
| 추천 이유 | 체험 정보만 근거로 이유 생성, 근거 검증 | 0.794 | 0/3 | 4.9초 | [평가](docs/eval/06-reason.md), [#39](https://github.com/eastminnn/InFrame-was/pull/39) |

### 구조

```mermaid
flowchart LR
    Q[질문] --> P[조건 추출<br>정규식]
    P --> V[벡터 검색<br>pgvector]
    P --> K[키워드 검색<br>Lucene + Nori]
    V --> F[RRF<br>후보 20개]
    K --> F
    F --> R[LLM 리랭크]
    R --> G[LLM 추천 이유]
```

| 단계 | 코드 |
|---|---|
| 전체 흐름 | [`ExperienceRecommender`](src/main/java/com/InFrame/domains/experience/recommend/ExperienceRecommender.java) |
| 조건 추출 | [`query/RuleQueryParser`](src/main/java/com/InFrame/domains/experience/recommend/query/RuleQueryParser.java) |
| 검색 | [`retrieval/HybridExperienceRetriever`](src/main/java/com/InFrame/domains/experience/recommend/retrieval/HybridExperienceRetriever.java), [`index/ExperienceKeywordIndex`](src/main/java/com/InFrame/domains/experience/recommend/index/ExperienceKeywordIndex.java) |
| 리랭크 | [`rerank/LlmReranker`](src/main/java/com/InFrame/domains/experience/recommend/rerank/LlmReranker.java) |
| 추천 이유 | [`reason/LlmReasonGenerator`](src/main/java/com/InFrame/domains/experience/recommend/reason/LlmReasonGenerator.java) |
| 평가 | [`src/eval`](src/eval/java/com/InFrame/eval) |

단계마다 인터페이스로 나눠 설정(`app.recommend.*`)으로 방법을 바꿀 수 있고, 위 비교는 모두 같은 평가로 쟀습니다.

### 고른 방법과 이유

| 결정 | 비교한 것 | 고른 이유 |
|---|---|---|
| 검색 뒤에 LLM 리랭크와 생성을 붙임 | 키워드 검색만 (Lucene BM25) | 키워드만 쓰면 nDCG 0.612, 분위기나 목적 질문 0.422, 오답 노출 3/3. 최종은 0.794, 0.663, 0/3 |
| 숫자 조건은 필터로 | 가격, 인원을 임베딩 글에 넣기 | 글에 넣어도 조건 질문 점수가 오르지 않음 |
| 조건 추출은 정규식 | LLM 추출 | 정확도가 같거나 높고(0.591, 0.584), LLM은 8배 느리며 질문에 없는 조건을 붙임 |
| 키워드 검색은 Lucene + Nori | PostgreSQL `pg_trgm` | 한국어는 두 글자 단어가 많아 동점이 많고, 조사가 붙으면 다른 단어로 봄 |
| 오답은 리랭크로 거름 | 유사도 하한 | 맞는 체험이 없는 질문과 정답이 있는 질문의 유사도가 겹쳐 하한을 정할 수 없음 |
| 리랭크는 `gpt-5.4-nano` | `gpt-4.1-mini` | 정확도 0.782 대 0.833, 평균 응답 3.1초 대 5.5초(최대 10.6초) |
| 근거 검증은 판정 모델 + 사람 | 판정 모델만 | 판정 모델이 같은 주장을 질문에 따라 다르게 판정함. 사람과 일치 96.7% |

### 운영을 위해 함께 고친 것

- **다시 인덱싱 ([#31](https://github.com/eastminnn/InFrame-was/pull/31)):** 문서 형식에 버전을 두고, 서버가 뜰 때 버전이 다르거나 빠진 체험 문서만 다시 넣습니다.
- **OpenAI 호출 시간 제한 ([#37](https://github.com/eastminnn/InFrame-was/pull/37)):** 응답 없는 LLM 호출 하나에 평가가 멈췄고, 원인은 HTTP 호출에 시간 제한이 없던 것이었습니다. 연결 3초, 응답 20초, 재시도 2회로 제한했습니다.
- **트랜잭션 분리:** MySQL 조회만 트랜잭션 안에서 하고, LLM을 기다리는 동안 DB 커넥션을 붙잡지 않습니다.
- **실패 시 대체 동작:** 리랭크가 실패하면 검색 순서로, 추천 이유 생성이 실패하면 이유 없이 응답합니다.

### 한계

- 추천 응답이 평균 약 5초입니다. 목록과 이유를 나눠 보내는 방식이 다음 과제입니다.
- 평가는 정답이 있는 질문 27개와 합성 데이터 기준입니다. 넓은 질문은 정답 목록이 완전하지 않아 점수가 낮게 나옵니다.
- 키워드 색인이 서버 메모리에 있어서, 서버를 늘리면 공용 검색 서버로 옮겨야 합니다.

## 2. 동시성

### 같은 시간대 중복 예약

[#19](https://github.com/eastminnn/InFrame-was/pull/19), [블로그 글](https://velog.io/@eastminn/project-5). 예약은 "이 시간대에 예약이 있나 조회 → 없으면 저장"이라, 동시에 들어온 요청이 모두 "없음"을 보고 저장했습니다.

| 수정 전: 10명 동시 예약 시 10건 모두 저장 | 수정 후: 1건 저장, 9건 409 |
|---|---|
| <img alt="수정 전 테스트 결과" src="docs/images/reservation-before.png" /> | <img alt="수정 후 테스트 결과" src="docs/images/reservation-after.png" /> |

| 방법 | 결과 (10명 동시 예약 × 20회) |
|---|---|
| 수정 전 | 10건 저장 |
| `synchronized` | 2건. 락이 풀린 뒤 커밋 전 틈에 다음 요청이 들어옴 |
| 예약 범위 `SELECT ... FOR UPDATE` | 1건이지만 데드락 9건. 없는 행을 잠그면 갭 락끼리 충돌하지 않음 |
| **체험 행 `SELECT ... FOR UPDATE` (적용)** | **1건, 나머지 409** |

<img width="100%" alt="체험 행 락 대기 상태" src="docs/images/reservation-lock-wait.png" />

- 체험 행 하나에만 레코드 락이 걸리고, 같은 체험의 다른 요청은 앞 요청이 커밋할 때까지 기다립니다.
- 유니크 제약은 취소된 예약이 행으로 남아 같은 시간대를 다시 예약할 수 없어서, 낙관적 락은 비교할 버전이 없어서 고르지 않았습니다.
- 락 대기 상한을 3초로 두고(MySQL 기본 50초), 넘으면 500 대신 503으로 응답합니다.
- k6로 100명이 같은 시간대에 동시 예약: 중복 9건 → 0건, p95 113ms → 335ms. 흩어진 부하(초당 100건)에서는 차이가 없었습니다.

### 좋아요 동시 클릭

[#11](https://github.com/eastminnn/InFrame-was/pull/11), [블로그 글](https://velog.io/@eastminn/db-1)

| 지표 (동시 요청 10건 × 20회) | 수정 전 | 수정 후 |
|---|---|---|
| 저장된 좋아요 수 | 10 | 최대 1 |
| 500 응답 | 9건 | 0건 |

- 유니크 제약을 걸고, 제약 위반은 "이미 좋아요"로 처리했습니다.
- 그 뒤 데드락이 남았습니다. `SHOW ENGINE INNODB STATUS`로 보니 삭제 표시된 레코드에 두 INSERT가 S 락을 함께 잡고 서로의 삽입 의도 락을 막고 있었고, MySQL 세션 3개로 재현했습니다.
- 토글은 다시 실행해도 안전하므로 데드락이면 짧게 기다렸다가 최대 3회 재시도합니다.

## 3. 그 밖의 수정

| 내용 | PR |
|---|---|
| 회원가입 시 권한 상승, OAuth 이메일 자동 연결, 토큰의 URL 노출 수정 | [#7](https://github.com/eastminnn/InFrame-was/pull/7) |
| 인증이 적용되지 않던 API와 JWT 예외로 인한 500 응답 수정 | [#5](https://github.com/eastminnn/InFrame-was/pull/5) |
| 잘못된 클라이언트 요청이 500으로 응답되던 문제 수정 | [#17](https://github.com/eastminnn/InFrame-was/pull/17) |
| 호스트 중복 등록, 탈퇴 실패, NPE, 지난 시간 예약, 0명 예약 수정 | [#9](https://github.com/eastminnn/InFrame-was/pull/9) |
| k6, Prometheus, Grafana 부하 테스트 환경 구성 | [#16](https://github.com/eastminnn/InFrame-was/pull/16) |
| 로컬 개발 환경(Docker Compose) 구성과 CI 정리 | [#3](https://github.com/eastminnn/InFrame-was/pull/3) |

## 테스트

- 테스트 150개를 PR마다 GitHub Actions에서 실행합니다.
- **동시성:** 스레드 10개를 `CountDownLatch`로 동시에 출발시키고 `@RepeatedTest(20)`으로 반복합니다. 수정 전 코드에서 20번 모두 실패하는 것을 먼저 확인한 뒤 고쳤습니다 ([`ReservationConcurrencyTest`](src/test/java/com/InFrame/domains/reservation/ReservationConcurrencyTest.java), [`LikeConcurrencyTest`](src/test/java/com/InFrame/domains/like/LikeConcurrencyTest.java)).
- **락 대기:** 다른 트랜잭션이 체험 행 락을 쥔 상태에서 예약하면 3초 안팎에 503이 오는지 확인합니다 ([`ReservationLockTimeoutTest`](src/test/java/com/InFrame/domains/reservation/ReservationLockTimeoutTest.java)).
- **LLM 단계:** 모델 응답과 호출 실패를 흉내 내서, 응답 정리와 실패 시 대체 동작을 확인합니다.
- **검색 품질:** 단위 테스트가 아니라 평가(`./gradlew evalRun`)로 잽니다.

## 기술 스택

| 구분 | 사용 |
|---|---|
| 백엔드 | Java 17, Spring Boot 3.4, Spring Data JPA, Spring Security (JWT, OAuth2) |
| 데이터베이스 | MySQL 8, PostgreSQL 17 + pgvector |
| AI 검색 | Spring AI 1.0 (OpenAI 임베딩과 채팅 모델), Lucene 9 + Nori |
| 테스트, 측정 | JUnit 5, k6, Prometheus, Grafana |
| 인프라 | Docker Compose, GitHub Actions, AWS EC2, S3 |

## 프로젝트 구조

```
src/
├── main/java/com/InFrame/
│   ├── domains/            도메인별 controller, service, repository, entity
│   │   └── experience/recommend/   AI 추천: query, retrieval, index, rerank, reason
│   ├── security/           JWT, OAuth2
│   └── common/             설정, 예외 처리
├── eval/                   추천 평가 코드와 데이터 (운영 jar 제외)
└── test/
docs/eval/                  단계별 평가 기록
loadtest/                   k6 부하 테스트
monitoring/                 Prometheus, Grafana 설정
```

## 실행

```bash
docker compose up -d                       # MySQL, pgvector, Prometheus, Grafana
export OPENAI_API_KEY=...                  # AI 추천에 필요
./gradlew bootRun --args='--spring.profiles.active=local'   # http://localhost:8081
./gradlew test                             # 로컬 MySQL과 pgvector가 떠 있어야 함
./gradlew evalRun -Plabel=baseline         # 추천 평가, 리포트는 build/eval/
```

## 서비스 소개

<details>
<summary>서비스 소개, 팀원, 주요 화면, ERD, 아키텍처, 컨벤션</summary>

<img width="1510" height="846" alt="Image" src="https://github.com/user-attachments/assets/d6927b13-6641-4da0-b4c3-c5ca64d56dfe" />

### 📖 프로젝트 소개
in경산은 단순한 장소 중심의 여행이 아닌, '사람(Host)'을 중심으로 하는 새로운 로컬 관광 서비스를 제안합니다. 대학 도시인 경산의 특성을 살려 로컬 경험과 관계를 중시하는 대학생 및 관광객에게 현지의 장인, 청년 사업가, 골목 상인, 예술가들과의 만남을 연결합니다.

### 🧑‍💻 팀원 소개
| 김동민 | 임태현 | 신혜진 |
|:------:|:------:|:------:|
| <img src="https://avatars.githubusercontent.com/u/80417179?v=4" alt="김동민" width="150"> | <img src="https://avatars.githubusercontent.com/u/165642906?v=4" alt="임태현" width="150"> |<img src="https://avatars.githubusercontent.com/u/139312570?v=4" alt="신혜진" width="150"> |
| BE | FE | FE |
| [GitHub](https://github.com/eastminnn) | [GitHub](https://github.com/Limtaehyeon) |[GitHub](https://github.com/hyeji-neee) |

### ✨ 주요 기능
<img width="1265" height="714" alt="Image" src="https://github.com/user-attachments/assets/2e298606-8319-4756-9ec3-e20b3ee792c3" />

### 사람 중심의 탐색, 캐릭터 맵 & 필터링 (Character Map)
단순한 장소 검색을 넘어, '누구를 만나러 갈까?'라는 질문에서 시작하는 새로운 탐색 경험을 제공합니다.

- 호스트 카테고리 필터링: 장인/명인, 청년 사업가, 골목 상인, 예술가 등 사용자가 원하는 유형의 인물을 쉽게 발견할 수 있습니다.

- 위치 기반 캐릭터 맵: 관광지 중심이 아닌, 로컬 호스트의 위치를 중심으로 지도를 표시하여 더욱 객관적이고 현장감 있는 탐색이 가능합니다.

<img width="1265" height="714" alt="Image" src="https://github.com/user-attachments/assets/e40c29ee-f026-4785-b9b0-96f83c761962" />

### 상황 맞춤형 AI 추천 서비스 (AI Recommendation)
사용자의 현재 기분과 상황을 이해하여 최적의 로컬 경험을 제안합니다.

- 문장 분석 추천: "조용한 곳에서 힐링하고 싶어", "시험 끝나고 친구랑 즐길 체험" 등 사용자가 입력한 문장을 AI가 분석하여 실시간으로 호스트와 프로그램을 추천합니다.

- 키워드 기반 매칭: '누구와', '무엇을', '어떻게' 할지에 대한 키워드를 바탕으로 개인화된 탐색 결과를 제공합니다.

<img width="1269" height="710" alt="Image" src="https://github.com/user-attachments/assets/bd2330f4-bbde-4b6b-8cf5-9021fae151b8" />

### 로컬 체험 예약 및 관리 (Booking System)
로컬에서 즐길 수 있는 다양한 프로그램을 손쉽게 예약하고 관리합니다.

- 실시간 예약 및 캘린더: 프로그램별 가능한 날짜와 시간을 확인하고 즉시 예약할 수 있는 시스템을 갖추고 있습니다.

- 상세 프로그램 정보: 소요 시간, 이용 가능 연령, 가격 정보 및 기존 이용객들의 생생한 리뷰를 통해 신뢰도 높은 선택을 돕습니다.

### 🗄️ ERD
<img width="1145" height="718" alt="Image" src="https://github.com/user-attachments/assets/effd37c6-e3f7-417b-aee4-c6406502da03" />

### ⚙️ 프로젝트 아키텍처
<img width="1266" height="707" alt="Image" src="https://github.com/user-attachments/assets/ab6850ff-f4d6-4af2-8597-f0fefa58d76d" />

### 📌 컨벤션
### 📚 커밋 메시지

| message | description                              |
| ------- |------------------------------------------|
| feat    | 📁 새로운 기능 추가, 기존 기능을 요구 사항에 맞추어 수정       |
| fix     | 🐛 기능에 대한 버그 수정                          |
| docs    | 📝 문서(주석) 수정                             |
| refactor| ✏️ 기능 변화가 아닌 코드 리팩터링                     |
| test    | ⚙️ 테스트 코드 추가/수정                          |
| chore   | 🛠️ 패키지 매니저 수정, 그 외 기타 수정 ex) .gitignore |

💡 **커밋 메시지 예시**
- feat : 로그인 폼 완성
- fix : 회원가입 에러 해결
- docs : 회원가입 로직 주석 수정
---

</details>
