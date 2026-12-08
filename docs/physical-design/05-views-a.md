# 5. 뷰와 권한 조회 - A

`V101__a_views.sql`의 일반 뷰는 심사 대기 목록의 조인과 NULL 결정을 공통화한다. 물리 복사나 materialized view가 아니므로 결정 즉시 다음 조회에서 사라지고 별도 갱신 작업이 없다.

```sql
CREATE VIEW v_review_pending AS
SELECT r.project_id, r.review_round, r.requested_at,
       p.name AS project_name, t.name AS team_name, m.name AS requester_name
FROM review r JOIN project p USING (project_id)
JOIN team t ON t.team_id = p.team_id
JOIN member m ON m.member_id = r.requested_by
WHERE r.decision IS NULL;
```

GET `/api/admin/reviews` → `ReviewService.pending`는 이 뷰를 requested_at,project_id 순으로 조회한다. 관리자 검사 후 호출하며 뷰 자체가 웹 사용자 권한을 식별하지는 않는다. `ProjectReviewIntegrationTest`는 대기 행 포함과 결정 후 제거를 검사한다. 새 DB와 이미 V201/V202가 적용된 DB는 Flyway out-of-order로 V101을 적용한다.

팀 권한은 캐시한 세션 role을 쓰지 않고 다음 실제 질의로 매번 판단한다.

```sql
SELECT role FROM team_member
WHERE team_id=:team AND member_id=:member AND status='ACTIVE';
SELECT member_id FROM team_member
WHERE team_id=:team AND role='LEADER' AND status='ACTIVE';
```

`TeamAuthorizationService`가 B 혜택 편집 및 D 정산/리워드에도 같은 계약을 제공한다. 관리 프로젝트는 project.team_id를 먼저 조회한다. 외부 관리자에게 팀 권한을 자동 부여하지 않는다. 탈퇴 완료 뒤 새 요청은 거부되며 대표 전용 쓰기는 팀 잠금 후 현재 권한을 다시 확인한다.
