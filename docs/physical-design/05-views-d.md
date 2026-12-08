# 5. 사용자 뷰 설계 — D

현재 D의 사용자 뷰는 JDBC 조회와 DTO로 제공하며 추가 SQL VIEW를 만들지 않았다. `v_refund_progress`는 선택 사항으로 남긴다. 기존 B `v_project_progress`는 이번 변경에서 수정하지 않는다.

| 사용자·목적 | API | 관계·주요 조건 | 구현 상태 |
|---|---|---|---|
| 개발팀 펀딩 결과·정산 | GET /api/manage/projects/{projectId}/settlement | project + settlement + member, refund/payment/pledge 상태 집계, job 이력 | 구현. A requireProjectMember 후 roleInProject; A 부재 시 503. 관리자도 팀 검사 생략 안 함 |
| 관리자 판정 목록 | GET /api/admin/operations | judged_at 존재 project, pledge/payment/refund 집계, settlement, 판정 최신순 | 구현. 페이지 프로젝트 선확정 후 환불 집계로 최적화; 전후 결과·실행계획은 d-operations-list-optimization.md |
| 관리자 운영 상세 | GET /api/admin/operations/projects/{projectId} | refund 원납부자/시도/사유, settlement_item, 정산 원장, job | 구현, ADMIN 권한 |
| 관리자 무결성 | GET /api/admin/integrity | IC-1~4, 지갑·자리·보관·정산 위반 | 구현. 네 검사를 같은 SQL 문 스냅샷에서 조회 |
| 개발팀 혜택별 후원자 | GET /api/manage/projects/{projectId}/rewards/groups, /rewards | project + benefit/pledge_benefit/pledge/member + delivery/email_log, 금액/상태 필터 | 구현·Q1 확정. ONGOING 읽기 전용, SUCCEEDED/RELEASED 지급 가능, 나머지 빈 대상. A는 테스트 대역 |
| 개발팀 CSV | GET /api/manage/projects/{projectId}/rewards.csv | 같은 권한/대상, 상태 ALL, UTF-8 BOM 및 계약 열 | 구현. 인용·개행·수식 방어, UI 다운로드 연결(계약 응답 검증) |
| 후원자 지급 상태·코드 | B의 GET /api/me/pledges | 본인 pledge/pledge_benefit ↔ delivery | 실제 B API로 FAILED 코드·수정·SENT·DIRECT_DONE 및 소유권 검증. 브라우저 시연은 대기, 별도 D 후원자 API 추가 안 함 |

목표 미달 환불 집계는 pledge.status를 PAID로 제한하지 않는다. 완료된 REFUNDED 후원이 집계에서 사라지면 완료율이 틀리기 때문이다. 취소/등록비 환불은 FUNDING_FAILED 집계에서 제외한다. 출시 정보는 정산 PAID와 독립적으로 표시하며 A의 공개 컴포넌트·등록 API 연결은 남아 있다.

실제 SQL과 실행계획은 [원시 JSON](evidence/d-physical-measurement.json)의 queries에 있으며 Java 파일 경로를 함께 기록한다. delivery/email_log 두 질의는 **설계 확인용**이며 리워드 API 구현·권한·정확한 화면 계약의 검증으로 간주하지 않는다.

후속 구현: [개별 지급·수정·재발송 API](d-reward-delivery.md)가 변경 결과를 원문 RewardRow로 반환한다. 이는 목록/그룹/CSV GET API 구현을 뜻하지 않는다. 실제 A 권한과 B 후원자 화면 연결은 별도 검증해야 한다.

[선택 외부 지급 후 B 조회 검증](d-bulk-direct-rewards.md)은 기존 B 컨트롤러를 MockMvc로 호출했다. 실제 A 로그인·권한과 브라우저 화면 전체 시연을 대체하지 않는다.

후속 [그룹·목록·CSV 구현 검증](d-reward-queries-csv.md)은 승인된 Q1 정책을 적용한 실제 JDBC/API 테스트다. 위의 설계 SELECT 측정은 과거 기록이며 새 SQL의 성능 검증을 뜻하지 않는다. Q2 집계 정책은 확정했고 Q3 공통 확장은 A/C 협의 대기다.

[UI-08 구현·검증](d-reward-ui.md): 그룹/상태별 조회·개별 입력/수정·재발송·선택 외부 지급·CSV 화면을 기존 API에 연결했다. Chromium 계약 응답 6개와 실제 API A 부재 503 차단 1개가 통과했다. 실제 A 정상 권한과 전체 지급 E2E, Q3 코드 자동 일괄 배정은 미완료다.
