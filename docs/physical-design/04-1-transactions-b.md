# 4.1 트랜잭션 분석 — B 담당 (B)

빈도는 공통 14.1의 피크 가정을 따른다. 후원 확정 분당 30, 상세 분당 300, 목록 분당 200.

## 트랜잭션 목록

| ID | 트랜잭션 | API | 피크 빈도 | 성격 |
|---|---|---|---|---|
| T-B01 | 프로젝트 목록 (분류별 마감 임박순) | `GET /api/projects` | 200/분 | 읽기 |
| T-B02 | 프로젝트 상세 + 혜택 안내 | `GET /api/projects/{id}`, `/benefit-preview` | 300/분 | 읽기 |
| T-B02p | 후원 미리보기 (잔액 포함) | `GET /api/projects/{id}/pledge-preview` | 60/분 (확정의 약 2배) | 읽기 |
| T-B03 | 후원 확정 | `POST /api/projects/{id}/pledges` | 30/분 | 갱신 (잠금) |
| T-B04 | 후원 결과 조회 | `GET /api/pledges/{id}` | 30/분 | 읽기 |
| T-B07 | 후원 취소 | `POST /api/me/pledges/{id}/cancel` | 2/분 (후원의 약 9%) | 갱신 (잠금) |
| T-B08 | 내 후원 목록 | `GET /api/me/pledges` | 50/분 | 읽기 |
| T-B01e | 혜택 그룹 편집 (DRAFT) | `GET/PUT /api/manage/projects/{id}/benefits` | 드묾 | 갱신 |

## 트랜잭션/릴레이션 교차표

R=읽기, I=삽입, U=수정, D=삭제, (S)=FOR SHARE, (X)=FOR UPDATE. 표에 없는 릴레이션(review, notice, settlement, settlement_item, job, email_log)은 B 트랜잭션이 쓰지 않는다.

| 트랜잭션 | member | team | team_member | project | benefit | pledge | pledge_benefit | wallet | payment | transfer | request_key | refund | delivery |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| T-B01 목록 | | R | | R | | R | | | | | | | |
| T-B02 상세 | | R | R¹ | R | R | R | | | | | | | |
| T-B02p 미리보기 | | | | R | R | | | R | | | | | |
| T-B03 후원 확정 | R | | | R(S) | R(X) U | I | I | R U(X) | I | I | I U | | |
| T-B04 결과 | | | | R | R | R | R | R | | | | | |
| T-B07 취소 | | | | R(S) | R(X) U | R(X) U | R U | R U(X) | R | I | I U | I | |
| T-B08 내 후원 | | | | R | R | R | R | | R | | | R | R |
| T-B01e 혜택 편집 | | | R | R(X) | D I | | | | | | | | |

¹ 비공개 상태 프로젝트일 때 팀원 여부 확인(A의 `TeamAuthorization`).

## 주요 질의의 WHERE · JOIN · ORDER BY 컬럼

| 트랜잭션 | 테이블 | WHERE | JOIN | ORDER BY | 사용 인덱스 |
|---|---|---|---|---|---|
| T-B01 | project | status='ONGOING', category, end_at > now | team_id | end_at, project_id | `ix_project_ongoing_cat_end` (부분) |
| T-B01 | pledge | project_id, status='PAID' | | | `ix_pledge_project_status` (Index Only) |
| T-B02 | project / v_project_progress | project_id | team_id, project_id | | `pk_project`, `ix_pledge_project_status` |
| T-B02 | benefit | project_id | | min_amount | `pk_benefit` |
| T-B03 | benefit | project_id, min_amount <= amount | | min_amount | `pk_benefit` 범위 스캔 |
| T-B03 | benefit (UPDATE) | project_id, min_amount, remaining > 0 | | | `pk_benefit` |
| T-B07 | pledge | pledge_id, member_id | | | `pk_pledge` |
| T-B07 | pledge_benefit ⋈ benefit | pledge_id, status='GRANTED' | (project_id, min_amount) | min_amount | `pk_pledge_benefit` 앞 컬럼 |
| T-B07 | payment | pledge_id | | | `uq_payment_pledge` |
| T-B08 | pledge | member_id | project_id, pledge_id → payment → refund | pledged_at DESC, pledge_id DESC | `ix_pledge_member_pledged`, `uq_payment_pledge`, `uq_refund_payment` |
| T-B08 | pledge_benefit | pledge_id IN (…) | benefit, delivery | pledge_id, min_amount | `pk_pledge_benefit` |
| D-07 (참고) | pledge_benefit | project_id, min_amount, status='GRANTED' | | | `ix_pledge_benefit_group` (부분) |
