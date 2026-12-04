# 4.4 디스크 공간 추정 — benefit · pledge · pledge_benefit (B)

계산 방법은 공통 14.2를 따른다. 페이지 8,192B, 페이지 헤더 24B, 라인 포인터 4B, B-tree 리프 채움 90%.
실측: 4.3과 같은 `launch_explain` DB(PostgreSQL 16.16)에서 `pg_relation_size`, `pg_total_relation_size`로 측정했다. 행 수는 실측 DB 기준이고, 연간 증가는 공통 14.1을 따른다.

## 행 크기 계산

| 테이블 | 컬럼 데이터 | 계산 | 행 크기 | 실측 평균 (`pg_column_size`) |
|---|---|---|---|---|
| benefit | project_id 8 + min_amount 8 + name 평균 20+1 + description 평균 150+1 + capacity 4 + remaining 4 | 24 + 196 → 8B 정렬 | **224B** | 200B |
| pledge | pledge_id·member_id·project_id·amount 8×4 + status 'PAID' 4+1 + pledged_at 8 (canceled_at은 NULL 비트맵) | 24 + 32 + 5 → 정렬 40 + 8 | **72B** | 74B |
| pledge_benefit | pledge_id·project_id·min_amount 8×3 + status 'GRANTED' 7+1 | 24 + 32 | **56B** | 56B |

## 테이블 크기

| 테이블 | fillfactor | 페이지당 행 | 초기 행 | 계산 페이지 | 계산 크기 | 실측 행 | 실측 페이지 | 실측 크기 | 1년 후 계산 |
|---|---|---|---|---|---|---|---|---|---|
| benefit | 80 | ⌊8,168×0.8 / 228⌋ = 28 | 800 | 29 | 232 KB | 800 | 26 | 208 KB | 1,600행 → 58p = 464 KB |
| pledge | 100 | ⌊8,168 / 76⌋ = 107 | 16,000 | 150 | 1.17 MB | 16,000 | 154 | 1.20 MB | 32,000행 → 300p = 2.34 MB |
| pledge_benefit | 100 | ⌊8,168 / 60⌋ = 136 | 28,000 | 206 | 1.61 MB | 35,508 | 269 | 2.10 MB | 56,000행 → 412p = 3.22 MB |

실측 pledge_benefit은 가정보다 행이 많다(4.3 측정 환경 참고). 실측 행 수 35,508로 다시 계산하면 262페이지라 실측 269페이지와 3% 안에서 맞는다.

## 인덱스 크기

항목 크기 = 8B(인덱스 튜플 헤더) + 키(8B 정렬) + 4B(라인 포인터). 리프 페이지당 항목 = ⌊8,168 × 0.9 / 항목⌋.

| 인덱스 | 키 (+INCLUDE) | 항목 | 페이지당 | 대상 행 | 계산 페이지 | 실측 페이지 | 실측 크기 |
|---|---|---|---|---|---|---|---|
| pk_benefit | 16 | 28 | 262 | 800 | 4 | 7 | 56 KB |
| pk_pledge | 8 | 20 | 367 | 16,000 | 44 | 46 | 368 KB |
| uq_pledge_pledge_project | 16 | 28 | 262 | 16,000 | 62 | 64 | 512 KB |
| ix_pledge_project_status | 8 + 'PAID' 5→8 + amount 8 = 24 | 36 | 204 | 16,000 | 79 | 110 | 880 KB |
| ix_pledge_member_pledged | 16 | 28 | 262 | 16,000 | 62 | 77 | 616 KB |
| pk_pledge_benefit | 24 | 36 | 204 | 35,508 | 175 | 178 | 1,424 KB |
| ix_pledge_benefit_group (GRANTED만) | 16 | 28 | 262 | 28,409 | 109 | 40 | 320 KB |

계산과 실측의 차이:
- **작은 인덱스(pk_benefit)**: 메타 페이지와 루트·내부 페이지가 고정으로 붙어 계산보다 크다.
- **ix_pledge_project_status, ix_pledge_member_pledged**: pledge_id 순서와 키 순서가 달라 삽입 위치가 흩어진다. 그래서 리프 분할이 생겨 평균 채움이 90%보다 낮은 약 65~75%가 된다. 실제 운영도 후원이 시간순으로 여러 프로젝트에 섞여 들어오므로 같은 경향이다.
- **ix_pledge_benefit_group**: 같은 `(project_id, min_amount)` 키가 수백 번 반복된다. PostgreSQL 13+의 B-tree 중복 제거(deduplication)가 키 하나에 TID 목록을 붙여 저장하므로 계산의 37% 크기다. INCLUDE 컬럼이 있는 인덱스(`ix_pledge_project_status`)에는 중복 제거가 적용되지 않는다.

## 합계 (테이블 + 인덱스, `pg_total_relation_size`)

| 테이블 | 실측 합계 | 1년 후 추정 (×2, 인덱스 포함) |
|---|---|---|
| benefit | 304 KB | 약 0.6 MB |
| pledge | 3,640 KB | 약 7.1 MB |
| pledge_benefit | 3,928 KB | 약 7.7 MB (가정 28,000행 기준이면 약 6.2 MB) |
| **B 합계** | **약 7.7 MB** | **약 15 MB** |

D가 전체 합계(4.4 통합)를 낼 때 위 실측값을 쓴다.
