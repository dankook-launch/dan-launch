# 10. Q3 코드 일괄 배정 확장

2026-12-08 사용자 지시에 따른 구현. 기존 역할별 원고의 당시 측정·미구현 상태와 구분한다. C/D 팀원의 별도 승인 기록은 아니다. 계약과 장애 복구 설명은 `../development/q3-implementation.md`를 참조한다.

## 10.1 C request_key 확장 (V301)

| 변경 | 물리 의미 |
|---|---|
| action CHECK | 기존 CHARGE/PLEDGE/CANCEL에 REWARD_BULK 추가 |
| input_hash VARCHAR(64) | Q3에 필수인 소문자 SHA-256 hex. 그 외 action은 NULL 허용 |
| failure_json JSONB | 확정 업무 실패의 코드·상태·메시지·details. 코드 원문 목록은 저장하지 않음 |

기존 요청 키 PK와 회원 FK, result_type/result_id를 재사용한다. 성공 result_type은 REWARD_BATCH다. Q3에만 별도 BoundRequestService 포트를 사용하며 기존 금융 멱등 포트 계약은 바꾸지 않는다.

## 10.2 D reward_batch (V401)

| 컬럼 | 타입·제약 |
|---|---|
| reward_batch_id | BIGINT BY DEFAULT IDENTITY, PK |
| request_key | VARCHAR(64) NOT NULL UNIQUE, request_key FK ON DELETE RESTRICT |
| member_id | BIGINT NOT NULL, member FK |
| project_id / min_amount | BIGINT NOT NULL, benefit 복합 FK |
| input_count | INTEGER NOT NULL, 1~1000 |
| assigned / skipped / leftover_codes | INTEGER NOT NULL, 각각 0 이상 |
| completed_at | TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp() |

CHECK assigned+leftover_codes=input_count. PK와 request_key UNIQUE의 B-tree 인덱스가 생성된다. 결과는 ID로 조회하므로 별도 조회 인덱스를 추가하지 않는다. FK NO ACTION(요청 키는 RESTRICT)은 참조 대상 삭제로 결과 연결이 사라지는 것을 막는다. DB 기본 힙/tablespace와 fillfactor를 사용한다. 파티셔닝·정리 TTL은 없다. 코드 원문은 기존 delivery/email_log에, 입력 fingerprint는 C request_key에만 저장한다.

## 10.3 접근·동시성·공간

현재 ACTIVE 팀원만 신규 배정과 결과 replay가 가능하다. request_key → team → project → pledge ID순 → pledge_benefit ID순으로 잠근다. 팀과 프로젝트는 FOR SHARE이며 다른 지급 경로와의 배정 충돌은 후원 행 FOR UPDATE로 직렬화한다. 한 업무 TX에 배정·로그·결과·키 성공을 묶고 업무 실패는 잠금이 유지되는 savepoint로 되돌린다.

업무 테이블 합계는 A 6 + B 3 + C 4 + D 7 = 20이다. 기존 4.4장의 19개 테이블 초기 합계는 과거 자료다. 아래 Q3 두 테이블 재측정과 4.4절의 새로운 취합값은 동일 DB 전체 용량·성능 실측과 구분한다.

## 10.4 실행 근거

실제 PostgreSQL 통합 테스트에서 동시 동일 키/다른 입력, 내구 바인딩 복구, 확정 실패 재현, 중간 INSERT 장애 전체 롤백, 권한 회수, 외부 지급 경합, 이메일 실패·재발송 및 IC-1~IC-4를 검증했다. 브라우저에서는 실제 서버 커밋 뒤 응답을 유실시키고 새로고침·동일 키 재시도로 최초 결과 유지와 추가 발송 없음, 새 키의 기존 지급 제외를 확인했다. 전체 17단계 시연 완료와는 구분한다.

## 10.5 Q3 물리 공간 재측정

재현: `python ops/measurements/q3-physical.py --output /tmp/q3-new`의 출력 경로 옵션으로 빈 디렉터리를 지정한다. 스크립트는 별도 PostgreSQL 16 컨테이너에서 실제 V1/V301/V401을 적용하며, 기존 DB에 접속하지 않는다. 근거는 `evidence/q3-physical-measurement.json`이다.

| 시나리오 | 기존 요청 수 | Q3 추가 요청 수 | 변경 전 request_key B | 변경 후 request_key B | reward_batch B | 두 테이블 순증 B |
|---|---|---|---|---|---|---|
| 초기 | 28000 | 2000 | 7143424 | 8052736 | 483328 | 1392640 |
| 1년 | 56000 | 4000 | 14442496 | 16244736 | 901120 | 2703360 |
| 3년 | 112000 | 8000 | 28000256 | 31924224 | 1720320 | 5644288 |

모든 수치는 table+index이며 VACUUM ANALYZE 후 측정했다. 전후에 동일 UUID 요청 키, 회원 순환 분포, 요청별 다른 시각을 사용했다. 회원은 초기 5,000명 및 연간 1,500명 증가, 요청은 초기 수량만큼 매년 증가한다고 가정했다. Q3 성공률 90%, 성공 배치당 코드 10개, 실패 JSON 고정 크기, 보관 삭제 없음이다. 이 합성 가정은 실제 사용량 예측이나 금융 정합성 검증 결과가 아니다. delivery/email_log의 추가 코드 저장량은 이번 두 테이블 비교에 포함하지 않는다.
