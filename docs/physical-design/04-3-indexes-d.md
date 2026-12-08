# 4.3 인덱스 선택과 실행계획 — D

> 아래 수치는 PR #35 당시 SQL의 측정 기록이다. 이후 관리자 목록은 페이지 프로젝트를 먼저 선택하도록 최적화했다. 현재 구현과 동일 환경 전후 비교는 [관리자 목록 최적화](d-operations-list-optimization.md)를 참고한다. 기존 원시 JSON은 덮어쓰지 않는다.

기준 main `531f9a8`. 기존 인덱스의 효과를 측정했으며 신규 인덱스·운영 질의·migration 변경은 없다. PostgreSQL 버전·설정, 실제 SQL, 각 5회 시간과 중간값 실행의 전체 JSON 계획은 [근거](evidence/d-physical-measurement.json)에 있다. [재현 방법](../../ops/measurements/README.md)을 따른다.

## 대상과 측정 조건

공통 14.1의 D 행 수를 초기·1년·3년 1/2/4배로 구성했다. 정확한 개수는 4.4에 있다. 기존 Java JDBC에서 추출한 9개 SELECT와 미구현 리워드 설계 질의 2개다. VACUUM (ANALYZE) 뒤 캐시를 비우지 않은 순차 5회, planner 기본 설정이며 enable_seqscan 강제 변경은 없다. 실행 시간은 EXPLAIN 내부 시간으로 접속·API·잠금 경합을 제외한다.

| 인덱스 | 대상·이유 | 제한 |
|---|---|---|
| ix_refund_open(status), PENDING/FAILED 부분 | 완료 이력을 제외하고 미처리 후보 탐색 | reason/project JOIN과 ORDER BY를 모두 해결하지 않음 |
| ix_settlement_open(status), PENDING/FAILED 부분 | 자동 지급·재시도 상태 후보 | settlement_id 정렬은 별도, 작은 테이블은 순차 스캔 가능 |
| ix_job_project_started(project_id,started_at DESC) | 프로젝트별 이력 최신순 | job_id 동률 정렬은 추가 처리 |
| ix_delivery_group_status(project_id,min_amount,status) | 그룹·상태 필터 | 조회/CSV는 후속 구현 완료. 아래 실측은 과거 설계 SELECT이며 새 SQL 실행계획은 별도 측정 필요 |
| ix_project_ongoing_end(end_at), ONGOING 부분 | D 마감 후보 시각·정렬 | clock_timestamp 조건 및 project_id 동률 정렬; 인덱스 이름만으로 모든 조건을 탐색 범위로 가정하지 않음 |
| ix_pledge_project_status(project_id,status) INCLUDE(amount) | 유효 후원액 합계 | D가 사용하는 B 인덱스, visibility 상태에 따른 index-only 조건 |
| pk/uq settlement·settlement_item·refund | 프로젝트/결제 유일성 및 관계 조회 | 무결성용 제약 인덱스를 성능 실험으로 제거하지 않음 |
| pk_email_log(delivery_id,attempt_no) | 지급별 발송 이력 순번 조회 | 설계 질의이며 재발송 쓰기 경합 검증은 별도 |

## 실행 시간과 선택된 계획

단위 ms, 5회 중간값. 최소·최대·5회 값은 JSON에 보존했다.

| 질의 | 초기 | 1년 | 3년 | 초기 반환 행 | 초기 사용 인덱스 |
|---|---|---|---|---|---|
| closing_candidates | 0.043 | 0.028 | 0.041 | 10 | 없음(순차 스캔 포함) |
| paid_amount | 0.035 | 0.037 | 0.049 | 1 | ix_pledge_project_status |
| refund_projects | 1.326 | 2.625 | 10.023 | 2 | ix_refund_open, uq_pledge_pledge_project |
| refund_targets | 1.413 | 0.162 | 0.169 | 80 | ix_refund_open, pk_project, uq_pledge_pledge_project |
| settlement_pending | 0.024 | 0.032 | 0.037 | 6 | 없음(순차 스캔 포함) |
| settlement_items | 1.321 | 0.124 | 0.123 | 1 | pk_pledge, pk_settlement_item |
| operations_list | 8.912 | 17.561 | 44.477 | 20 | 없음(순차 스캔 포함) |
| project_jobs | 0.042 | 0.041 | 0.055 | 3 | ix_job_project_started |
| team_settlement | 0.036 | 0.035 | 0.037 | 1 | pk_member |
| delivery_group_design | 0.049 | 0.048 | 0.052 | 60 | ix_delivery_group_status |
| email_history_design | 0.030 | 0.035 | 0.037 | 2 | pk_email_log |

`closing_candidates`는 초기 200개 프로젝트에서 순차 스캔, 400/800개에서는 ix_project_ongoing_end를 선택했다. `settlement_pending`도 초기 130·1년 260행은 순차 스캔, 3년 520행은 ix_settlement_open을 선택했다. 특정 규모가 일반적인 전환 임계값이라는 뜻은 아니다.

`paid_amount`는 INCLUDE(amount)로 Index Only Scan을 선택했다. VACUUM 직후 측정이므로 운영 갱신이 많은 상황에서도 같은 heap fetch 수라고 가정하지 않는다. `refund_targets`·`settlement_items`는 커진 데이터셋에서 조인 계획이 바뀌어 오히려 더 빨라졌다. 데이터량과 시간의 단순 비례를 적용하지 않는다.

## 인덱스 제거 비교

격리 DB에서 대상 인덱스 하나만 트랜잭션 안에서 제거하고 같은 SELECT를 5회 실행한 뒤 ROLLBACK했다. 아래는 존재/제거 중간값이다. 실행 순서가 고정이므로 작은 차이를 안정적인 성능 향상률로 해석하지 않는다.

| 질의·제거 인덱스 | 초기 존재/제거 ms | 1년 존재/제거 ms | 3년 존재/제거 ms |
|---|---|---|---|
| refund_projects / ix_refund_open | 1.326 / 1.366 | 2.625 / 2.883 | 10.023 / 10.648 |
| project_jobs / ix_job_project_started | 0.042 / 0.043 | 0.041 / 0.055 | 0.055 / 0.087 |
| delivery_group_design / ix_delivery_group_status | 0.049 / 0.329 | 0.048 / 0.531 | 0.052 / 1.102 |

## 해석과 후속 후보

- 리워드 그룹 설계 질의는 ix_delivery_group_status가 선택돼 범위를 줄였다. 이 결과는 해당 SELECT의 근거이며 실제 리워드 API·발송·권한 구현 완료 근거는 아니다.
- refund 후보는 부분 인덱스를 써도 payment/pledge/project 조인이 남는다. 초기 인덱스 제거 차이가 작고 3년 조회는 약 10ms였다. 쿼리·분포를 함께 검토하며 인덱스 하나로 병목 해결을 단정하지 않는다.
- 관리자 목록 `operations_list`는 20행을 반환해도 전체 판정 프로젝트를 후원/결제/환불과 조인·집계한 뒤 정렬·LIMIT한다. 초기 8.912ms → 3년 44.477ms로 관측됐다. 다음 개선 후보는 판정 프로젝트 페이지를 먼저 확정한 뒤 해당 프로젝트만 집계하는 구조다. total count·정렬·페이지 의미를 유지하는지 검증한 후 별도 구현한다. 이번에는 운영 SQL을 변경하지 않았다.
- job_id 동률 정렬만 보고 복합 인덱스를 추가하지 않는다. 현재 프로젝트당 소수 job이며 측정 비용이 작다.

이 결과는 웜 캐시 단일 실행자의 합성 데이터 SELECT 측정이다. p95, TPS, 실제 API 지연, I/O 최악값, 종료 후 1분 내 판정 성능은 미측정이다.
