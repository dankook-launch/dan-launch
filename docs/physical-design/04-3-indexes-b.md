# 4.3 인덱스 선택 — B 담당 (B)

## 측정 환경
- PostgreSQL 16.16 (Docker `postgres:16`), 로컬 PC, 모든 페이지가 공유 버퍼에 올라온 상태(`shared hit`).
- 공통 14.1 가정으로 별도 DB `launch_explain`에 V1 + V201 적용 후 데이터 적재: member 5,000 / team 300 / project 200(ONGOING 60) / benefit 800 / pledge 16,000 / pledge_benefit 35,508 / payment 16,000 / refund 3,600. 적재 후 `VACUUM ANALYZE`.
- 후원은 인기 프로젝트에 몰리도록 제곱 분포로 넣었다(프로젝트 1번에 1,090건). pledge_benefit은 누적형 비율이 높아 가정(1.75)보다 많은 후원당 2.2행이 됐다.
- 명령: `EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)`. 아래 계획은 출력의 핵심 줄만 옮겼다.

## 인덱스별 선택 이유

| 인덱스 | 대상 질의 (API) | 선택 이유 |
|---|---|---|
| `ix_pledge_project_status (project_id, status) INCLUDE (amount)` | 목록의 모금액 서브쿼리(B-09), 상세 `v_project_progress`(B-02), D의 마감 판정 합계 | 모금액 `SUM(amount) WHERE project_id=? AND status='PAID'`를 힙을 읽지 않고 인덱스만으로 계산(Index Only Scan). amount는 검색 조건이 아니므로 키가 아니라 INCLUDE에 둔다 |
| `ix_pledge_member_pledged (member_id, pledged_at DESC)` | 내 후원 목록(B-08) | 회원별 최신순. 회원당 후원 수가 적어(평균 3~4건) 정렬은 메모리에서 바로 끝난다 |
| `ix_pledge_benefit_group (project_id, min_amount) WHERE status='GRANTED'` | 혜택 그룹별 지급 대상(D-07 리워드 발송), IC-2 | 부분 인덱스로 취소된 행을 빼서 작게 유지. 같은 키가 많아 B-tree 중복 제거가 잘 된다(4.4: 계산 109페이지 → 실측 40페이지) |
| `ix_project_ongoing_cat_end (category, end_at) WHERE status='ONGOING'` | 목록 분류 필터 + 마감 임박순(B-09) | 진행 중 프로젝트만 담은 부분 인덱스. 종료된 프로젝트가 쌓여도 크기가 늘지 않는다 |
| `pk_benefit (project_id, min_amount)` | 후원 확정의 자격 그룹 잠금, 상세 혜택 목록 | PK가 `project_id = ? AND min_amount <= ?` 범위 스캔과 `ORDER BY min_amount`를 그대로 지원 |
| `uq_payment_pledge (pledge_id)`, `uq_refund_payment (payment_id)` (C·D 소유) | 내 후원의 결제·환불 조인, 취소 | 유일 제약이 만든 인덱스를 조인에 그대로 쓴다 |

## EXPLAIN 결과

### Q1. 목록 (B-09, category = DIGITAL, LIMIT 12)
```
Limit (actual time=0.111..0.291 rows=12)            Buffers: shared hit=38
  Sort  Sort Key: p.end_at, p.project_id  quicksort 26kB
    Hash Join (t.team_id = p.team_id)
      Seq Scan on team t (rows=300)                 -- 3페이지뿐이라 순차 스캔이 더 싸다
      Bitmap Heap Scan on project p (rows=15)
        Bitmap Index Scan on ix_project_ongoing_cat_end  Index Cond: category='DIGITAL'
  SubPlan 1 (loops=12)
    Aggregate
      Index Only Scan using ix_pledge_project_status on pledge pl
        Index Cond: project_id = p.project_id AND status = 'PAID'   Heap Fetches: 0
Execution Time: 0.332 ms
```
모금액 서브쿼리는 페이지에 보이는 12개 프로젝트만 실행되고(loops=12) 힙을 전혀 읽지 않는다(Heap Fetches 0).

### Q2. 상세 (B-02, v_project_progress, 후원 1,090건인 인기 프로젝트)

**인덱스 전·후 비교 ①: 뷰 정의 개선 (V202)**

V201 뷰는 `COUNT(pl.pledge_id)`를 썼다. pledge_id가 `ix_pledge_project_status`에 없어서 인덱스로 행을 찾은 뒤 힙 154페이지를 다 읽었다.
```
-- V201: COUNT(pl.pledge_id)
GroupAggregate                                          Buffers: shared hit=163
  Bitmap Heap Scan on pledge pl (rows=1090)  Heap Blocks: exact=154
    Bitmap Index Scan on ix_pledge_project_status
Execution Time: 0.999 ms
```
후원이 없을 때 `pl.project_id`도 NULL이 되므로 `COUNT(pl.project_id)`로 바꿔도 결과는 같다. 그러면 인덱스 키만으로 계산된다. 이 변경을 `V202__b_progress_index_only.sql`로 반영했다.
```
-- V202: COUNT(pl.project_id)
Index Only Scan using ix_pledge_project_status on pledge pl (rows=1090)  Heap Fetches: 0
                                                        Buffers: shared hit=13
Execution Time: 0.293 ms
```
**읽은 페이지 163 → 13 (−92%), 실행 시간 0.999 → 0.293 ms.** 상세는 피크 분당 300건이라 효과가 가장 크다.

### Q3. 내 후원 (B-08, 후원 4건인 회원)
```
Sort  Sort Key: pl.pledged_at DESC, pl.pledge_id DESC   Buffers: shared hit=35
  Nested Loop Left Join
    Nested Loop
      Nested Loop
        Bitmap Heap Scan on pledge pl
          Bitmap Index Scan on ix_pledge_member_pledged  Index Cond: member_id = 77
        Index Scan using pk_project on project p
      Index Scan using uq_payment_pledge on payment pay
    Index Scan using uq_refund_payment on refund r
Execution Time: 0.068 ms
```

### Q4. 혜택 그룹별 지급 후원 (D-07, 프로젝트 1 · 10,000원 그룹)
```
Bitmap Heap Scan on pledge_benefit pb (rows=870)  Heap Blocks: exact=260
  Bitmap Index Scan on ix_pledge_benefit_group  Index Cond: project_id = 1 AND min_amount = 10000
                                                  Buffers: shared hit=2
Execution Time: 0.356 ms
```
부분 인덱스 조건(`status='GRANTED'`)이 질의 조건과 같아서 플래너가 이 인덱스를 고른다. 인덱스 자체는 2페이지만 읽는다.

### Q5. 후원 확정 3단계: 자격 그룹 잠금
```
LockRows (rows=3)                                    Buffers: shared hit=11
  Sort  Sort Key: min_amount
    Bitmap Heap Scan on benefit
      Bitmap Index Scan on pk_benefit  Index Cond: project_id = 1 AND min_amount <= 30000
Execution Time: 0.034 ms
```
잠그는 행이 프로젝트당 많아야 10개(혜택 그룹 최대 10)라 잠금 구간이 매우 짧다.

## 인덱스 전·후 비교 ②: 인덱스를 지웠을 때

트랜잭션 안에서 `DROP INDEX ix_pledge_project_status, ix_pledge_member_pledged` 후 측정하고 `ROLLBACK`했다.

| 질의 | 인덱스 없음 | 인덱스 있음 | 읽은 페이지 |
|---|---|---|---|
| 모금액 `SUM(amount) WHERE project_id=1 AND status='PAID'` | Seq Scan, 15,130행 걸러 냄, **1.324 ms** | Index Only Scan, Heap Fetches 0, **0.176 ms** | 154 → 6 |
| 내 후원 `WHERE member_id=77 ORDER BY pledged_at DESC` | Seq Scan, 15,996행 걸러 냄, **1.027 ms** | Bitmap Index Scan, **0.037 ms** | 154 → 6 |

인덱스가 없으면 두 질의 모두 pledge 전체(154페이지)를 읽는다. pledge는 연 16,000행씩 늘어나 비용이 행 수에 비례해 커진다. 인덱스를 쓰면 대상 프로젝트·회원의 행 수에만 비례한다. 목록은 한 화면에 12개 프로젝트의 합계를 구하므로 인덱스가 없으면 요청 하나에 약 12 × 1.3 ms가 더 든다.

## 만들지 않은 인덱스
- `benefit(remaining)`: 자주 바뀌는 컬럼이라 인덱스가 있으면 HOT 갱신이 안 된다(3.1 fillfactor). 조회는 항상 `project_id`로 하므로 필요 없다.
- `pledge(project_id, pledged_at)`: 프로젝트별 후원 목록 화면이 없다(후원자 목록은 D-07이 pledge_benefit으로 조회).
- `pledge_benefit(pledge_id)` 단독: PK의 앞 컬럼이 pledge_id라 PK로 충분하다.
