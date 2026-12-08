# 관리자 운영 목록 조회 최적화

기준: PR #35 머지 main `9e4ce40`, PostgreSQL 16.16. [OperationsQueryService](../../backend/src/main/java/kr/ac/dankook/launch/settle/operations/OperationsQueryService.java)의 목록 SQL만 변경했다. DTO·API·권한·파라미터 검증·total count·상세 조회·인덱스·migration은 그대로다. #20 전체 완료를 의미하지 않는다.

## 변경과 동등성 근거

기존 SQL은 판정된 프로젝트 전체를 pledge/payment/refund/settlement와 조인·집계한 뒤 정렬·LIMIT/OFFSET했다. 새 SQL은 MATERIALIZED CTE에서 `judged_at IS NOT NULL`, `judged_at DESC, project_id DESC`, LIMIT/OFFSET으로 프로젝트 페이지를 먼저 고른 뒤 같은 조인·환불 집계를 수행한다. 결과에도 같은 정렬을 적용한다.

페이지 선정 조건·정렬은 프로젝트 컬럼만 사용하고, 외부 LEFT JOIN은 프로젝트 행을 제거하지 않는다. settlement.project_id UNIQUE로 프로젝트당 정산은 최대 1건이며 환불 집계는 프로젝트당 1행을 만든다. 따라서 이 스키마·조건에서는 프로젝트 페이지 선정을 집계 앞으로 옮겨도 동일한 행·순서를 얻는다. 향후 환불 집계값 필터/HAVING 또는 환불 건수 정렬을 추가하면 이 논리를 다시 검토해야 한다.

CTE는 같은 SQL 문에 포함되어 페이지 선정과 집계가 같은 스냅샷을 사용한다. 별도 total count SQL과 내용 SQL 사이 동시 변경 가능성은 기존 READ COMMITTED 동작 그대로이며 두 문장을 하나의 스냅샷으로 바꾸는 변경은 하지 않았다.

## 결과 검증

- 이전 SQL을 [테스트 리소스](../../backend/src/test/resources/settle/operations-list-before.sql)에 고정했다. 운영에서 이전 SQL을 선택하는 분기나 대체 구현은 없다.
- 새 [PostgreSQL 통합 테스트 4개](../../backend/src/test/java/kr/ac/dankook/launch/settle/operations/OperationsListIntegrationTest.java): size 1/2/3/20/100의 모든 페이지 및 빈 다음 페이지, 모든 Row·PageResponse 필드, 판정시각 동률의 project_id 내림차순, 페이지 중복/누락, Integer.MAX_VALUE 페이지의 long offset, 판정 전 제외를 대조했다.
- PENDING/FAILED/DONE 환불 혼합, REFUNDED 후원의 완료 환불 포함, CANCEL/REVIEW_REJECTED 제외, 결제 없는 후원·환불 없는 후원·후원 없는 프로젝트, null 정산과 PENDING/FAILED/PAID 정산을 확인했다.
- MockMvc 전체 JSON을 이전 SQL의 응답과 비교하고 ADMIN 200·미인증 401·USER 403·잘못된 page/size 400을 확인했다.
- 회귀용 SQL 데이터는 각 테스트 트랜잭션에서 롤백된다. 금융 원장 생성 테스트가 아니며, 금융 무결성은 기존 실제 B/C/D 테스트를 별도 유지한다.
- 별도 합성 DB의 초기/1년/3년 규모에서 **47개 경계 페이지**(size 1/7/20/100, 첫/중간/마지막/범위 밖)의 모든 컬럼·행 순서가 일치했고, 각 규모의 빈 DB에서도 두 SQL 모두 빈 결과였다.

현재 전체 백엔드 **99개 통과(실패·오류·스킵 0)**. 프론트 build/lint도 통과했다. UI는 변경하지 않았으며 이번에 실제 브라우저 전체 시연을 다시 수행한 것은 아니다.

## 동일 환경 전후 실행계획

[측정기](../../ops/measurements/d-operations-list.py)는 이전 물리 설계와 같은 d-fixture.sql을 일회용 PostgreSQL에 적재한다. 각 경우 두 SQL을 워밍업 1쌍 뒤 5쌍 측정하며 실행 순서를 번갈아 바꾼다. 아래는 **같은 실행에서 얻은 전후 중간값**으로 이전 PR의 다른 실행 시간과 혼합하지 않았다. 3개 규모×4개 페이지 조건×2개 SQL×6회=144회 EXPLAIN 중 워밍업 제외 120개 시간 샘플을 보존했다.

| 규모(판정 프로젝트) | page / size | 이전 ms | 이후 ms |
|---|---|---:|---:|
| 1배 (190) | 0 / 20 | 9.992 | 4.705 |
| 1배 (190) | 4 / 20 | 8.749 | 4.255 |
| 1배 (190) | 9 / 20 | 9.239 | 1.358 |
| 1배 (190) | 0 / 100 | 8.888 | 7.943 |
| 2배 (380) | 0 / 20 | 17.689 | 2.574 |
| 2배 (380) | 9 / 20 | 19.502 | 2.606 |
| 2배 (380) | 18 / 20 | 17.718 | 2.509 |
| 2배 (380) | 0 / 100 | 18.611 | 11.496 |
| 4배 (760) | 0 / 20 | 51.042 | 3.335 |
| 4배 (760) | 18 / 20 | 45.222 | 3.330 |
| 4배 (760) | 37 / 20 | 44.270 | 3.283 |
| 4배 (760) | 0 / 100 | 45.967 | 18.135 |

원자료·최소/최대·각 5회 시간·대표 전체 계획·버퍼: [JSON](evidence/d-operations-list-measurement.json).

첫 페이지 20건의 새 계획에서 CTE는 20개 프로젝트를 반환하고, 집계 전 조인 결과는 1,600행(프로젝트당 후원 80개)이었다. 2/4배 규모에서는 pledge/payment 인덱스 조회를 선택했다. 초기 규모는 여전히 pledge/payment 전체 순차 스캔을 선택하며 refund 순차 스캔도 남는다. **모든 테이블을 페이지 분량만 읽는다는 뜻은 아니다.** 비용이 큰 집계·정렬 입력이 줄어든 효과와 planner 선택을 구분한다.

100건 페이지에서도 모든 측정 규모에서 중간값이 감소했지만 초기 규모의 차이는 작다. page offset 탐색과 total count의 비용은 남아 있고, 대규모 페이지 이동의 최악 성능까지 개선했다고 주장하지 않는다. 이번에는 추가 인덱스를 만들지 않았다.

## 재현·한계

```sh
python3 ops/measurements/d-operations-list.py
# 빈 출력 디렉터리를 지정하려면 --output /tmp/d-list-new-run
```

SQL 합성 데이터·기본 planner·VACUUM 후 웜 캐시·단일 실행자의 결과다. 실제 운영 부하, API 전체 지연(count/네트워크 포함), p95/TPS·동시 갱신 경합·마감 1분 보장으로 해석하지 않는다. 권한 없는 A/B/C 금융 흐름을 가짜 운영 구현으로 대체하지 않았고 이번 합성 데이터의 IC 통과를 주장하지 않는다. A 연동·리워드·demo·전체 공간 합계·전체 시연 등 기존 미완료는 유지한다.
