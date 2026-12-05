# 4.5 동시성 제어 설계 — D

업무 트랜잭션은 공통 READ COMMITTED를 사용한다. 후보 조회 자체로 처리 권한을 확보하지 않고 worker에서 행 잠금 후 상태를 다시 확인한다. 이번 실행계획 측정은 SELECT만 수행하며 잠금 경합 성능을 측정한 결과가 아니다.

```mermaid
sequenceDiagram
    participant B as 후원 트랜잭션(B)
    participant P as project 행
    participant D as 마감 트랜잭션(D)
    B->>P: FOR SHARE, 모집 시각 확인
    Note over B,D: 종료 시각 도래
    D->>P: FOR UPDATE 요청, 대기
    B->>B: 후원·혜택·잔액·원장 확정
    B->>P: COMMIT, 잠금 해제
    P-->>D: 배타 잠금 획득
    D->>D: PAID 합계·보관 잔액 대조
    D->>P: 판정·대상 생성 후 COMMIT
```

| 업무 | 잠금·원자성 | 중복·실패 방어 |
|---|---|---|
| 마감 | project FOR UPDATE → PAID 집계·보관 잔액 조회 → 확정/대상/job | ONGOING·DB 시각 재확인, settlement 프로젝트 UNIQUE, refund 결제 UNIQUE. 실패 시 업무 롤백 후 별도 실패 job |
| 즉시 환불 | A/B 호출자의 선행 잠금 → 새 refund → C wallet ID 오름차순 | MANDATORY로 호출자에 참여. uq_refund_payment와 uq_transfer_refund. 호출자가 실패하면 함께 롤백 |
| 목표 미달 배치 환불 | pledge FOR UPDATE → refund FOR UPDATE → C wallet ID 오름차순 | DONE 재확인, 상태·원납부자·금액 대조, 원장 UNIQUE. 자동은 PENDING, 관리자만 FAILED 포함 |
| 정산 | team FOR UPDATE → project FOR SHARE → settlement FOR UPDATE → C wallet ID 오름차순 | PAID 재확인, 현재 대표 조회, 원장 (settlement_id,type) UNIQUE, moveAll 원자 처리 |
| 개별 리워드 변경 | team FOR SHARE → project FOR SHARE → pledge FOR UPDATE → pledge_benefit FOR UPDATE → delivery FOR UPDATE(수정/재발송) | 최초 지급 복합 UNIQUE·409, 재발송 MAX 차수+1과 로그/상태 변경 원자 처리. 동시 요청·롤백 검증, 실제 A 권한 경합은 대기 |
| 선택 외부 지급 | team(S) → project(S) → 모든 pledge(X, ID순) → pledge_benefit(X) → delivery INSERT | 기존 지급 건너뛰기, 반복/반대 입력 동시 요청·개별 EMAIL 경합·중간 실패 전체 롤백 검증 |
| 코드 일괄(예정) | 개별 지급과 호환되는 대상 잠금 순서 필요 | Q2/Q3 코드 배정 결과·요청 재전송 정책 미확정, 서비스 미구현 |

배치 orchestration은 `Propagation.NEVER`, 건별 처리는 TransactionTemplate + MANDATORY worker다. 업무 롤백이 끝난 후 REQUIRES_NEW에서 실패 상태를 기록하고, 늦은 실패가 DONE/PAID를 덮지 않도록 조건을 둔다. job 시작·종료도 별도 트랜잭션이므로 프로세스가 중단되면 RUNNING job이 남을 수 있다. 업무 상태를 기준으로 재개하며 완료되지 않은 job을 자동 복구하는 기능까지 구현했다고 주장하지 않는다.

## 검증 근거와 한계

- TS-04: 실제 B/C/D 후원 잠금 대기를 pg_stat_activity로 확인, 커밋 후 판정·마감 후 신규 요청 거부. [마감 근거](d-phase1-closing.md).
- TS-08/09: 건별 실패·정상 건 유지·재실행·같은 환불 동시 요청·늦은 실패 보호. [환불 근거](d-phase2-refunds.md).
- TS-07: 수수료·지급 원자성, 중복 지급, 실패 롤백·재실행, 대표 위임 잠금 프로토콜. [정산 근거](d-settlement-integrity.md). 실제 A 대표 위임 API는 미검증이다.
- 복구 후 미처리 환불만 재개하고 완료 건 추가 지급이 없음을 확인했다. [운영 근거](08-operations.md).
- 개별 리워드: 동시 최초 지급 2건 중 1건만 성공, 동시 재발송은 두 시도 모두 별도 차수로 기록. [리워드 근거](d-reward-delivery.md). 요청 재전송 멱등성을 추가한 것이 아니며 실제 A 팀원 변경 경합은 미검증이다.

fixedDelay 60초·후보 LIMIT 50·순차 처리만으로 종료 후 1분 내 판정을 보장할 수 없다. 잠금 대기·대상 수·worker 시간을 포함한 부하 검증은 남아 있다. 이번 SQL 실행 시간은 그 보장을 대신하지 않는다.

선택 외부 지급의 신규 경합·원자성 검증은 [별도 근거](d-bulk-direct-rewards.md)를 따른다. 정렬된 잠금으로 입력 순서에 따른 경합을 제어하되 대규모 요청 처리량이나 실제 A 권한 변경 경합까지 검증한 것은 아니다.
