# 6 DB 보안 — C

## 역할 분리

launch_owner는 Flyway 전용 DDL 소유자, launch_app은 애플리케이션 DML 계정이다. 두 역할 모두 NOSUPERUSER/NOCREATEDB/NOCREATEROLE/NOREPLICATION이다. 별도 운영자 계정으로 V1 적용 후 ops/db-roles.sql을 실행한다. 스크립트는 기존 역할 비밀번호를 임의 변경하지 않는다. 암호는 psql 변수로 전달하며 저장소에 실제 값을 적지 않는다.

| 테이블 | SELECT | INSERT | UPDATE | DELETE |
|---|---|---|---|---|
| member, team_member, project, review, pledge, pledge_benefit, wallet, request_key, job, refund, settlement, delivery | O | O | O | — |
| benefit | O | O | O | O (DRAFT 교체용) |
| team, notice, payment, transfer, settlement_item, email_log | O | O | — | — |
| Flyway schema history | — | — | — | — |

launch_app은 public 스키마 사용과 시퀀스 USAGE/SELECT만 받으며 CREATE는 받지 않는다. 뷰는 SELECT만 허용한다. 향후 owner 마이그레이션의 테이블/시퀀스 기본 권한도 설정하지만 신규 테이블 UPDATE/DELETE는 필요한 목록에 명시적으로 추가해야 한다.

## 적용 순서

1. 검증 전용 환경에서 운영자 계정으로 Flyway 마이그레이션을 적용한다.
2. `psql -v owner_password='<owner secret>' -v app_password='<app secret>' -f ops/db-roles.sql`을 DDL 권한 계정으로 실행한다. 기존 테이블·뷰·원장 불변 함수의 소유권을 launch_owner로 옮긴다.
3. ops/verify-db-roles.sql로 누락·과다 권한을 검사한다.
4. 운영 Compose의 DB_USER=launch_app, DB_PASSWORD=앱 암호, FLYWAY_USER=launch_owner, FLYWAY_PASSWORD=owner 암호를 설정한다. 초기 DB 운영자 암호는 DB_ADMIN_PASSWORD로 분리한다. 기존 볼륨의 암호는 환경변수 변경으로 갱신되지 않는다.
5. app을 재기동해 Flyway와 실제 로그인/충전/거래 내역/수입을 확인한다. 기존 운영자 연결은 검증이 끝날 때까지 보관한다.

2026-12-04 별도 리허설 DB에 실제 스크립트를 적용하고 권한 검사 DO를 통과했다(evidence/c-db-roles.txt). 이후 Flyway=launch_owner, 앱=launch_app으로 app을 재기동하고 실제 Chromium 로그인·충전·동일 키 replay·거래 내역·수입 E2E 2개를 모두 통과했다.

## 이중 방어와 한계

transfer·email_log의 수정·삭제는 앱 권한으로 차단하고 fn_forbid_modify 트리거로도 거부한다. 테이블 소유자는 트리거를 변경할 수 있으므로 앱이 owner로 접속하지 않는 것이 중요하다. OS UID 10001은 컨테이너 실행 권한이며 PostgreSQL 역할 권한과 별개다.

세션/CSRF·서버 권한 검사는 A 공통 보안을 따른다. DB 앱 계정에는 업무상 여러 테이블 DML 권한이 있으므로 회원별 접근 범위는 서비스가 검증해야 한다. 백업은 D의 절차를 따르며 파일은 소유자만 읽을 수 있는 권한(예: Unix 600)과 제한된 저장 경로를 사용한다. 실제 백업·복구 성공을 C 검증으로 대신 선언하지 않는다.
