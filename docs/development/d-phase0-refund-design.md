# D Phase 0 — RefundService 초안과 실패 기록 설계

관련 이슈: [#4](https://github.com/dankook-launch/dan-launch/issues/4). 기준 커밋: `810fc507a35858837a67203d337b71b196b8ff22`.
상태: 공통 계약에 맞춘 Java/SQL 초안. A/C 구현과 Gradle 골격이 없어 실행 검증 전이다. Phase 1의 동작 완료로 간주하지 않는다.

## 1. 계약 확인

원문 공통 6.3 / D.2의 시그니처를 유지한다.

```java
long refundImmediately(long paymentId, RefundReason reason);
```

| 사유 | 허용 원결제 | 출금 | 입금 | 상태 변경 책임 |
|---|---|---|---|---|
| REVIEW_REJECTED | REG_FEE | 플랫폼 지갑 | payment.member_id의 지갑 | A가 심사·프로젝트 상태 변경 |
| CANCEL | PLEDGE | pledge 경유 프로젝트 보관 지갑 | payment.member_id의 지갑 | B가 자리 복구·pledge CANCELED |
| FUNDING_FAILED | PLEDGE | 프로젝트 보관 지갑 | payment.member_id의 지갑 | D 배치가 pledge REFUNDED |

FUNDING_FAILED 조합은 문서대로 허용한다. 다만 이미 마감에서 등록한 PENDING 환불은 refundImmediately를 다시 호출하지 않는다. 별도 배치 실행 경로에서 기존 refund_id를 잠그고 처리해야 한다.

- CHARGE 환불, 사유와 유형 불일치, 잘못된 입력: INVALID_INPUT.
- 원결제 미존재: NOT_FOUND.
- 필수 관계·금액 불일치: INVALID_STATE. 이 검사는 문서의 상태를 확장하지 않고 공통 오류를 사용한다.
- payment_id의 환불 UNIQUE 위반: ALREADY_REFUNDED. 다른 제약 위반을 중복 환불로 덮지 않는다.
- refund_id 반환. HTTP API를 새로 만들지 않는다. A/B의 API 오류 매핑을 사용한다.
- 반환 대상은 현재 대표나 호출자가 아니라 원결제의 회원이다.

## 2. 코드 경계

| 파일 | 책임 |
|---|---|
| settle/refund/RefundServiceImpl.java | 입력·사유 검증, MANDATORY 경계, 지갑 조회·원장 호출·완료 기록 조합 |
| settle/refund/RefundRepository.java | 원결제 조회, 환불 INSERT RETURNING, 신규 환불 DONE UPDATE |
| settle/refund/RefundPayment.java | 원결제 회원·금액·후원 경유 프로젝트 조회 결과 |
| settle/SettleErrorCode.java | 이번 초안에 필요한 ALREADY_REFUNDED |
| settle/FaultInjector.java | 문서의 beforeRefund/beforePayout 시그니처 |
| settle/NoFaultInjector.java | 기본 고장 주입 없음. demo 구현은 Phase 3에서 Primary로 지정 |

기본 구현은 기존 common 포트를 import하며 common 파일을 생성하지 않는다. A의 임시 RefundService Bean은 현재 없으므로 삭제하지 않았다. Phase 1에서 A 코드와 합칠 때 명시적으로 교체해야 한다.

## 3. 즉시 환불 트랜잭션

```text
A 심사 결정 트랜잭션 또는 B 취소 트랜잭션
  ├─ 호출자 권한·상태 검사 및 선행 행 잠금
  ├─ refundImmediately (MANDATORY)
  │   ├─ 원결제 조회·사유 검증
  │   ├─ refund PENDING 삽입 (원결제 금액, payment_id UNIQUE)
  │   ├─ 지갑 ID 조회 (직접 지갑 잠금 없음)
  │   ├─ FaultInjector.beforeRefund
  │   ├─ C LedgerService.move(REFUND, ..., TransferCause.refund(id))
  │   └─ refund DONE, attempt_count+1, completed_at=clock_timestamp()
  ├─ 호출자 나머지 상태 변경
  └─ 전체 커밋 또는 전체 롤백
```

호출자는 A.심사 반려 또는 B.취소 문서의 잠금 순서를 지킨다. B는 project FOR SHARE→pledge FOR UPDATE→benefit 순으로 잠근 뒤 환불을 호출한다. D는 뒤늦게 project 잠금을 다시 취득하지 않는다. 지갑 잠금은 C가 wallet_id 오름차순으로 처리한다.

새 환불은 자신의 트랜잭션에서 생성한 행이므로 별도 기존 환불 잠금 경로가 필요하지 않다. 중복 INSERT는 DB UNIQUE로 차단한다. DB 오류를 변환한 후에는 예외를 즉시 전파해 트랜잭션을 롤백하며, 오류가 발생한 트랜잭션 안에서 추가 SQL을 실행하지 않는다.

즉시 환불 실패 시 refund INSERT 자체가 롤백되므로, 존재하지 않는 refund_id에 FAILED를 기록하면 안 된다. A의 심사 결정 또는 B의 취소도 함께 롤백된다. B 요청 키의 실패 기록은 B/C 책임이며 D가 중복 기록하지 않는다.

## 4. 배치 실패 기록 설계 (Phase 2 구현 예정)

마감 판정에서 PENDING 환불을 커밋한 뒤 배치는 각 refund_id에 대해 다음을 수행한다.

```text
트랜잭션 없는 배치 조정자
  별도 트랜잭션: REFUND job RUNNING 생성
  각 환불 ID:
    업무 TransactionTemplate:
      원결제/후원 식별 → pledge FOR UPDATE → refund FOR UPDATE
      DONE이면 금전 이동 없이 종료
      PENDING/FAILED 및 업무 대상 검사
      faultInjector → LedgerService.move → refund DONE → pledge REFUNDED
    업무 트랜잭션이 실제 롤백된 후 catch:
      requiresNewTx: refund FAILED, attempt_count+1, last_error 최대 500자
      WHERE status <> 'DONE' 로 이미 완료된 결과 덮어쓰기 방지
  별도 트랜잭션: job completed/failed 및 DONE/PARTIAL_FAIL, ended_at 갱신
```

- 자동 실행은 PENDING, 관리자 재실행은 PENDING·FAILED. 완료 건의 외부 관리자 요청은 NOT_RETRYABLE, 작업 내부 동시 재실행에서 DONE을 만나면 추가 지급 없이 종료.
- 재실행 방어: 대상 필터 + 잠금 후 상태 재확인 + uq_transfer_refund.
- 한 건 실패는 다른 건의 성공을 롤백하지 않는다. 배치 전체에 큰 @Transactional을 붙이지 않는다.
- 같은 클래스 내부 호출로 REQUIRES_NEW가 적용됐다고 가정하지 않는다. 공통 requiresNewTx를 사용한다.
- 실패 기록 자체가 실패하면 별도 운영 로그로 남기고 정상 완료로 보고하지 않는다. Phase 2에서 집계·재실행 동작을 검증한다.
- 추후 신규 즉시 환불과 배치가 금전 이동 절차를 공유하더라도, 선행 잠금·DONE 재확인·pledge 상태 변경 책임을 유지한다. 이번 신규 전용 markImmediateDone을 배치 재실행에 그대로 사용하지 않는다.

## 5. 테스트 준비와 실제 연동 조건

RefundServiceImplTest에는 원납부자 반환, 후원 경유 프로젝트 지갑, 유형/사유 불일치, 없는 원결제, 잘못된 입력, 관계 누락, 중복 제약 오류 매핑, 다른 DB 오류 전파, 원장 실패·고장 주입 시 DONE 미기록을 작성했다.

이 테스트는 Mockito 기반 호출 계약 검사다. 직접 객체 생성은 Spring 프록시를 사용하지 않으므로 트랜잭션 원자성을 증명하지 않는다. Constraints static mock 또한 실제 PostgreSQL 제약 이름 추출을 검증하지 않는다.

Phase 1에 반드시 추가·실행할 검증:

- [ ] A의 Gradle·common 코드와 연결해 Java 21 컴파일 및 위 단위 테스트 실행.
- [ ] Spring Bean을 트랜잭션 없이 호출하면 MANDATORY 오류 발생.
- [ ] 실제 PostgreSQL에서 원납부자 반환·원장 1건·refund DONE 확인.
- [ ] refund/transfer 제약 실패 및 원장 이동 중 실패 시 전체 잔액·환불·원장 롤백 확인.
- [ ] 환불 성공 이후 A/B 호출자의 후속 처리 실패도 전체 롤백되는지 확인.
- [ ] uq_refund_payment 중복이 실제 ALREADY_REFUNDED로 매핑되는지 확인.
- [ ] A 심사 반려·B 취소의 선행 잠금·상태 변경·요청 키 책임과 연결.
- [ ] C의 LedgerService 실제 구현 연동 및 IC-1/IC-3 등 정합성 검사.

Phase 2의 기존 환불 동시 실행은 TS-09, 건별 실패 복구는 TS-08에서 검증한다. 단위 테스트 통과만으로 이 결과를 대신하지 않는다.

## 6. 선행 작업과 결정 사항

| 연결 상대 | 필요한 것 | 현재 확인 상태 |
|---|---|---|
| A #1 | Gradle wrapper/build, application, V1, common enums/errors/ports, transaction 설정 | 기준 커밋에 없음 |
| C #7 | WalletService·LedgerService 구현, PostgreSQL Testcontainers 지원 | 기준 커밋에 없음 |
| A #5 | Fixtures·팀 권한 | 기준 커밋에 없음 |
| A #9 / B #10 | 심사 반려·후원 취소 호출부 | 실제 통합 대기 |

Q1~Q3 리워드 정책은 이번 환불 초안을 막지 않는다. 리뷰 규칙은 README와 PR 템플릿/원문 간 차이가 있어 머지 전에 확인한다. 이번 작업은 원격 이슈·댓글·PR을 변경하지 않는다.
