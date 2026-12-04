# 4.5 공통 동시성

격리 수준은 PostgreSQL READ COMMITTED다. 돈·자리·상태 변경은 서비스 public 메서드 트랜잭션 안에서 끝낸다. 별도 빈 또는 TransactionTemplate로 경계를 만들며 같은 객체 내부 호출만으로 REQUIRES_NEW가 적용된다고 가정하지 않는다.

```mermaid
flowchart LR
 K[request_key 선점] --> T[team] --> P[project] --> R[review 또는 pledge] --> B[benefit 금액 오름차순] --> S[refund 또는 settlement] --> W[wallet ID 오름차순] --> L[transfer INSERT]
```

지갑 잠금·변경은 C LedgerService에 집중한다. 후원/취소는 프로젝트 FOR SHARE, 마감은 FOR UPDATE로 충돌시켜 진행 중 후원이 커밋된 뒤 판정한다. 한 종류의 여러 행은 항상 PK 오름차순으로 잠근다. 선착순 remaining과 잔액은 조건부 UPDATE로 줄여 영향 행 수 0을 업무 오류로 처리한다.

시각은 SQL clock_timestamp()를 사용한다. now()/CURRENT_TIMESTAMP는 트랜잭션 시작 시각이므로 잠금 대기 후 마감 시각 재검사에 사용하지 않는다. lock_timeout 5초와 교착 오류는 BUSY(503)로 매핑한다. 교착이 관찰되면 재시도로 감추기 전에 잠금 순서 위반을 확인한다.

C07 수입 집계와 플랫폼 잔액은 한 SQL 문장의 동일 스냅샷에서 읽는다. 읽기 전용 페이지의 count와 content는 별도 문장이므로 동시 삽입 시 페이지 개수가 바뀔 수 있다. 쓰기 원자성과 페이지 스냅샷 안정성을 혼동하지 않는다.
