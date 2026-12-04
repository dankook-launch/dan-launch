# 5. 사용자 뷰 설계 — 후원자 뷰 (B)

후원자(로그인 전 방문자 포함)가 보는 데이터는 **SQL VIEW 1개 + 질의 묶음**으로 제공한다. 뷰는 여러 API가 함께 쓰는 집계에만 만들고, 화면 하나만 쓰는 질의는 Repository에 둔다.

## v_project_progress (모금 현황)

```sql
-- V201__b_views.sql 생성 → V202__b_progress_index_only.sql 에서 COUNT 대상 변경
CREATE OR REPLACE VIEW v_project_progress AS
SELECT p.project_id,
       COALESCE(SUM(pl.amount) FILTER (WHERE pl.status = 'PAID'), 0) AS raised_amount,
       COUNT(pl.project_id)     FILTER (WHERE pl.status = 'PAID')     AS supporter_count
  FROM project p LEFT JOIN pledge pl ON pl.project_id = p.project_id
 GROUP BY p.project_id;
```

- `raised_amount`: 유효(PAID) 후원액 합계. 취소·환불된 후원은 빠진다.
- `supporter_count`: 유효 후원 건수.
- `WHERE project_id = ?`로 조인하면 플래너가 조건을 뷰 안으로 밀어 넣는다. 그래서 그 프로젝트의 `ix_pledge_project_status` 범위만 Index Only Scan으로 읽는다(4.3 Q2: 13페이지, 0.29 ms).
- 판정이 끝난 프로젝트(SUCCEEDED·FAILED·RELEASED)는 화면에 D가 확정해 둔 `project.confirmed_amount`를 보여 준다(`ProjectQueryService`). 환불로 PAID가 줄어도 확정 모금액은 그대로 보이게 하기 위해서다.

### 이 뷰를 쓰는 API
| API | 화면 | 사용 |
|---|---|---|
| `GET /api/projects/{id}` (B-02) | 프로젝트 상세 | `JOIN v_project_progress v ON v.project_id = p.project_id` → 모금액, 후원자 수, 달성률 |

목록(`GET /api/projects`, B-09)은 페이지 단위(12건)로만 필요하므로 뷰 대신 같은 식을 스칼라 서브쿼리로 쓴다. 뷰를 조인하고 정렬·LIMIT을 걸면 플래너가 모든 진행 중 프로젝트의 합계를 먼저 계산할 수 있기 때문이다.

## 후원자 뷰의 나머지 질의

| 사용자 화면 | API | 릴레이션 | 질의 요지 |
|---|---|---|---|
| 프로젝트 탐색 (UI-03) | `GET /api/projects?category&page` | project, team, pledge | ONGOING · 종료 전 · 분류, `end_at` 오름차순, 모금액 서브쿼리 |
| 프로젝트 상세 (UI-04) | `GET /api/projects/{id}` | project, team, v_project_progress, team_member | 공개 상태가 아니면 팀원·관리자만 (그 외 404) |
| 혜택 안내 / 금액별 미리보기 | `GET /api/projects/{id}/benefit-preview?amount` | project, benefit | `ORDER BY min_amount`, 구간 상한 = 다음 그룹 min − 1, 매진 여부 |
| 후원 확인 (UI-05) | `GET /api/projects/{id}/pledge-preview?amount` | project, benefit, wallet | 위 + 내 잔액·예상 잔액·부족 여부 |
| 후원 완료 | `GET /api/pledges/{id}` | pledge, project, pledge_benefit, benefit, wallet | 본인 후원만 |
| 내 후원 (UI-09) | `GET /api/me/pledges` | pledge, project, payment, refund, pledge_benefit, benefit, delivery | 2개 질의: 후원 헤더(최신순, 결제·환불 상태) + `pledge_id IN (…)`으로 지급 혜택·발송 상태·코드 |

### 내 후원 질의
```sql
SELECT pl.pledge_id, pl.amount, pl.status AS pledge_status, pl.pledged_at, pl.canceled_at,
       p.project_id, p.name AS project_name, p.image_url, p.status AS project_status, p.end_at,
       (pl.status = 'PAID' AND p.status = 'ONGOING' AND p.end_at > clock_timestamp()) AS cancelable,
       r.status AS refund_status, r.reason AS refund_reason, r.completed_at AS refunded_at
  FROM pledge pl
  JOIN project p   ON p.project_id = pl.project_id
  JOIN payment pay ON pay.pledge_id = pl.pledge_id
  LEFT JOIN refund r ON r.payment_id = pay.payment_id
 WHERE pl.member_id = :me
 ORDER BY pl.pledged_at DESC, pl.pledge_id DESC;

SELECT pb.pledge_id, b.min_amount, b.name, pb.status AS grant_status, d.method, d.status AS delivery_status, d.code_url
  FROM pledge_benefit pb
  JOIN benefit b ON b.project_id = pb.project_id AND b.min_amount = pb.min_amount
  LEFT JOIN delivery d ON d.pledge_id = pb.pledge_id AND d.project_id = pb.project_id AND d.min_amount = pb.min_amount
 WHERE pb.pledge_id IN (:pledgeIds)
 ORDER BY pb.pledge_id, b.min_amount;
```
헤더와 혜택을 한 질의로 조인하면 후원 행이 혜택 수만큼 늘어난다. 그래서 두 번으로 나누고 애플리케이션에서 `pledge_id`로 묶는다(N+1 없음, 질의 항상 2번).
`cancelable`은 DB에서 계산한다. 화면은 이 값으로 취소 버튼을 보여 주지만, 실제 취소 가능 여부는 취소 트랜잭션이 FOR SHARE 잠금 아래 다시 확인한다.

## 개발팀 뷰와의 경계
혜택 그룹 편집(`GET/PUT /api/manage/projects/{id}/benefits`)은 개발팀 뷰다. 같은 `benefit` 테이블을 쓰지만 권한 검사(A의 `TeamAuthorization.requireProjectMember`)를 거친다. 정리는 A의 `05-views-a.md`에 맞춘다.
