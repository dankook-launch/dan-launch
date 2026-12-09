# Q3 코드 일괄 배정 구현

> 2026-12-09 상태: Q3는 PR #49로 main 반영, demo/연속 1~17단계도 완료됐다. 아래 제안·후속 시연 표기는 작성 당시 기록이다. 최신 [D 인계](d-final-handoff.md)와 [동일 조건 20테이블 실측](../physical-design/04-4-total.md)을 따른다.

2026-12-08. 사용자 지시 “q3가 선행되야하면 구현후에 하자”에 따라 A가 C 요청 키 확장과 D API/UI를 함께 구현했다. C/D 팀원의 별도 승인 기록을 뜻하지 않는다. 이전 A 검토안과 D 제안의 미구현 상태는 이 문서로 갱신한다. PR #29의 전체 17단계 시연은 후속 작업이다.

## API와 화면

`POST /api/manage/projects/{projectId}/rewards/bulk`, 필수 `Idempotency-Key`, 본문 `{minAmount,codes}`, 응답 `{assigned,skipped,leftoverCodes}`. 현재 ACTIVE 팀원, 세션·CSRF가 필요하고 관리자도 우회하지 않는다. 신규 배정은 SUCCEEDED/RELEASED에서만 허용한다.

양수 minAmount, 코드 1~1,000개, 각 1~500자이며 공백만 있는 코드는 거부한다. 순서·중복·유효 코드의 앞뒤 공백을 보존한다. PAID/GRANTED 대상을 후원 시각·ID 순으로 배정하며 기존 지급을 건너뛴다. 이메일 실패도 코드를 소비한 배정이며 기존 재발송으로 처리한다. `assigned+leftoverCodes=입력 수`, skipped는 기존 지급 대상 수다.

서버는 UTF-8 JSON 배열 `["REWARD_BULK:v1","projectId 십진수","minAmount 십진수",codes]`의 SHA-256을 비교한다. 다른 회원/action은 기존 REQUEST_KEY_MISMATCH/400, 같은 키의 다른 입력은 REQUEST_BODY_CHANGED/409다. 성공 replay는 재집계하지 않고 최초 결과를 반환한다. 성공·실패 replay 모두 현재 팀 권한을 검사한다.

화면은 확인 시 UUID와 본문을 고정해 계정/프로젝트/혜택별 sessionStorage에 보관한다. 네트워크 오류·5xx 후 동일 요청을 명시적으로 재시도하고 같은 탭의 새로고침도 복구한다. 입력을 임의 수정하거나 새 키를 자동 생성하지 않는다. 확정 결과 후 임시 코드를 지우며 새 작업 버튼으로 다음 배정을 시작한다. 저장이 차단되면 최초 전송을 하지 않는다. 닫힌 탭의 복구는 제공하지 않는다.

## 트랜잭션과 장애 복구

C `BoundRequestService`는 REQUIRES_NEW로 입력 바인딩을 선점한다. 업무 TX에서 request_key FOR UPDATE → team FOR SHARE → project FOR SHARE → 모든 pledge ID순 → pledge_benefit ID순으로 잠근다. 배정 순서와 잠금 순서는 분리한다. 개별 지급/bulk-direct도 같은 후원 행 잠금으로 직렬화된다.

요청·팀·프로젝트 잠금 뒤 savepoint를 만들고 배정·email_log·reward_batch·성공 키를 함께 커밋한다. 업무 오류는 savepoint까지 되돌린 뒤 동일 TX/키 잠금에서 오류 상태·코드·메시지·details를 저장하고 커밋 이후 반환한다. 롤백과 별도 실패 기록 사이의 경합 구간을 만들지 않는다. perform 내부에서 rollback-only를 유발하는 업무 서비스 프록시를 호출하지 않는다.

DB 장애/잠금 시간 초과는 전체 업무를 롤백하고 BUSY/503을 반환한다. 내구성 있는 PROCESSING 바인딩은 남으므로 같은 입력만 잠금을 다시 획득해 복구할 수 있다. 실제 프로세스를 강제 종료한 시험 대신 선점 후 업무가 없는 상태를 통합 테스트에서 재현했다. 키/결과 정리 TTL은 없다. 기존 CHARGE/PLEDGE/CANCEL 경로는 유지한다.

## 스키마와 검증

V301은 request_key에 REWARD_BULK action, input_hash, failure_json을 추가한다. V401은 D 소유 reward_batch를 추가한다. 업무 테이블은 20개가 된다. 기존 19개 테이블 공간 측정은 과거 근거로 보존하며 새 테이블을 포함한 용량 실측으로 주장하지 않는다.

실제 PostgreSQL 통합 테스트는 동일 키 동시 요청, 다른 입력 경합, 실패 결과 재현, 선점 후 복구, 중간 INSERT 오류의 전체 롤백, 권한 회수, bulk-direct 경합, 모의 이메일 실패/재발송, 입력·HTTP 보안을 검증한다. 매 테스트 후 IC-1~IC-4를 확인한다. 기존 스키마 업그레이드와 A 권한 포트 부재의 503도 회귀 검사한다. 최종 실행 결과는 PR 검증 기록에 기재한다.
