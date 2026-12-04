# 4.5 C 원장·멱등성

WalletService 생성, PaymentService 생성, LedgerService 이동, 요청 키 acquire/succeed는 MANDATORY로 호출자 트랜잭션에 참여한다. ChargeFacade는 트랜잭션을 열지 않고 ChargeTxService가 업무 트랜잭션을 소유한다. 업무 예외로 롤백된 뒤 IdempotencyService.recordFailure가 REQUIRES_NEW로 실패를 기록한다.

```mermaid
sequenceDiagram
 participant UI as 충전 화면
 participant F as Facade
 participant TX as ChargeTxService
 participant DB as PostgreSQL
 UI->>UI: UUID 생성·보관
 UI->>F: POST + Idempotency-Key
 F->>TX: charge
 TX->>DB: request_key INSERT ON CONFLICT DO NOTHING
 alt 새 키
  TX->>DB: payment INSERT
  TX->>DB: wallet ID 순 FOR UPDATE
  TX->>DB: wallet 입금 + transfer INSERT
  TX->>DB: request_key SUCCEEDED + COMMIT
  TX-->>UI: 201 replay=false
 else 기존 키 (경합이면 앞 트랜잭션 종료 대기)
  TX->>DB: 회원/action 검증·저장 결과 조회
  TX-->>UI: 200 replay=true 또는 저장 오류
 end
 UI->>UI: 성공하면 새 키·지갑 캐시 무효화
```

네트워크/서버 오류 재시도는 원래 금액·키를 함께 보존하고 입력을 잠근다. 회원/action이 다른 키는 REQUEST_KEY_MISMATCH다. 실패 기록은 ON CONFLICT DO NOTHING으로 기존 성공을 덮어쓰지 않는다. 원장은 전체 명령을 먼저 검증하고 모든 관련 지갑을 한 번에 잠근 뒤 명령 순서대로 출금·입금·INSERT한다.

실제 PostgreSQL 16 결과(전체 53개 테스트 성공): TS05 동시 2회 충전 → 결제·원장 각각 1개, replay 1개. C04 10,000원에서 3,000원 동시 출금 10건 → 정확히 3건 성공, 잔액 1,000원. C03 양방향 50회씩 총 100회 이동 → 교착 0, 잔액 합계 보존. TS02 부족 잔액과 moveAll 후속 실패 → 선행 이동·결제까지 롤백. 정산 FEE 600원 뒤 PAYOUT 9,401원으로 잔액 부족을 유도하면 FEE·PAYOUT 모두 롤백, 프로젝트 10,000원과 플랫폼 잔액이 보존된다. C07 정상 FEE/PAYOUT 정산 → 플랫폼 순수입 일치. 원장 UPDATE/DELETE 거부 및 IC-1~4 0행. 근거는 evidence/c-tests.txt와 c-integrity.txt다.
