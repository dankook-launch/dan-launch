# 4.5 동시성 제어 — 후원 확정 · 취소 (B)

격리 수준은 공통(C)과 같은 **READ COMMITTED**다. 전역 잠금 순서는 다음과 같다.
`request_key → project → pledge → benefit(min_amount 오름차순) → refund → wallet(wallet_id 오름차순)`

## 트랜잭션별 잠금 순서

| 단계 | 후원 확정 (`PledgeTxService.pledge`) | 후원 취소 (`CancelTxService.cancel`) |
|---|---|---|
| 0 | `request_key` INSERT (선점, C) | `request_key` INSERT (선점, C) |
| 1 | `project` **FOR SHARE** + 모집 중 재확인 | `project` **FOR SHARE** + 모집 중 재확인 |
| 2 | — | `pledge` **FOR UPDATE** (PAID 확인) |
| 3 | `benefit` 자격 그룹 **FOR UPDATE** (min_amount ↑) | `benefit` 지급 그룹 **FOR UPDATE OF b** (min_amount ↑) |
| 4 | 조건부 `UPDATE benefit … remaining > 0` | `UPDATE benefit … remaining + 1` |
| 5 | `pledge`, `pledge_benefit` INSERT | `pledge_benefit` → CANCELED |
| 6 | `payment` INSERT, 원장 이동: `wallet` FOR UPDATE (C, id ↑) | `refund` INSERT + 원장 이동: `wallet` FOR UPDATE (D→C) |
| 7 | `request_key` 성공 기록 | `pledge` → CANCELED, `request_key` 성공 기록 |

## 1) 마지막 한 자리 경쟁 (TS-03)

정원 1, 남은 자리 1인 그룹에 T1·T2가 동시에 후원한다.

```
시간 →     T1                                         T2
 t0   request_key 선점                            request_key 선점 (키가 다르므로 둘 다 성공)
 t1   project FOR SHARE ─────────────────────────  project FOR SHARE   (공유 잠금끼리는 호환 → 둘 다 통과)
 t2   benefit(10000) FOR UPDATE  ✔ 획득
 t3                                               benefit(10000) FOR UPDATE  ⏳ T1 커밋까지 대기
 t4   remaining 1→0, pledge·결제·원장
 t5   COMMIT ─────────────────────────────────────▶ 잠금 획득, 최신 행 다시 읽음: remaining = 0
 t6                                               target 다시 계산 ≠ expectedMinAmounts
                                                  → BENEFIT_CHANGED (details.preview) → ROLLBACK
```
- T2는 잔액이 빠지지 않는다(원장 이동 전에 롤백). 화면은 "차감액 0원"과 바뀐 혜택을 보여 준다.
- 잠금을 FOR UPDATE로 먼저 잡기 때문에 T2가 오래된 remaining으로 계산하는 일이 없다. 조건부 UPDATE(`remaining > 0`)는 그 위의 이중 방어다.
- 같은 프로젝트 후원끼리는 benefit을 항상 **min_amount 오름차순**으로 잠근다. 그래서 "T1은 A→B, T2는 B→A" 같은 순환 대기(교착)가 생기지 않는다(SIR-11).

## 2) 마감과의 상호작용 (TS-04)

D의 마감 판정은 `project FOR UPDATE`로 상태를 바꾼다. 후원·취소는 `FOR SHARE`다.

```
시간 →     마감(D)                                    후원(B)
 t0   project FOR UPDATE ✔
 t1                                               project FOR SHARE ⏳ (FOR UPDATE와 충돌 → 대기)
 t2   status ONGOING → FAILED/SUCCEEDED, 합계 확정
 t3   COMMIT ─────────────────────────────────────▶ 잠금 획득, 최신 행: status ≠ ONGOING
 t4                                               open = false → PROJECT_NOT_OPEN, ROLLBACK
```
반대로 후원이 먼저 FOR SHARE를 잡으면 마감이 기다린다. 마감은 후원이 커밋한 뒤 그 후원까지 포함해 합계를 낸다. 그래서 **"마감 합계에 빠진 후원"이나 "마감 뒤에 들어온 후원"은 생기지 않는다.**
FOR SHARE끼리는 호환되므로 같은 프로젝트에 후원이 몰려도 project 행에서 직렬화되지 않는다. 직렬화는 그룹 단위 benefit 잠금에서만 일어난다.

## 3) 멱등성 (TS-05)
- 같은 `Idempotency-Key`로 두 요청이 동시에 오면 `request_key` PK INSERT가 하나만 성공한다. 다른 하나는 PK 대기 뒤 BUSY(처리 중)가 되거나, 끝난 뒤라면 첫 결과를 `replay=true`로 돌려받는다.
- 실패한 요청(BENEFIT_CHANGED 등)은 Facade가 `recordFailure`(REQUIRES_NEW)로 결과를 남긴다. 같은 키로 다시 보내면 같은 오류를 받는다. 화면은 업무 오류 뒤 새 키를 만들고, 네트워크 오류·BUSY 뒤에는 같은 키로 재시도한다.

## TS 결과 (PostgreSQL 16 Testcontainers, `PledgeIntegrationTest`)

모든 테스트가 끝날 때 IC-1·IC-2·IC-3 정합성 질의가 0행인지 함께 확인했다.

| 테스트 | 시나리오 | 결과 |
|---|---|---|
| TS01 누적형 25,000 | 혜택 1·2·3 지급, 정원 그룹 10→9, 지갑 −25,000 / 보관 +25,000 | 통과 |
| TS01b 택1형 25,000 | pledge_benefit 1행(20,000), 10→9 | 통과 |
| TS02 잔액 부족 | 409 INSUFFICIENT_BALANCE, pledge 0행, 자리·잔액 불변 | 통과 |
| TS03 마지막 한 자리 동시 2건 | 성공 1 · BENEFIT_CHANGED 1, remaining 0, 실패자 잔액 불변 | 통과 |
| TS03 부하: 정원 10, 동시 50건 | **성공 정확히 10건, remaining 0, 소요 379 ms** | 통과 |
| TS04 종료 시각 직후 | PROJECT_NOT_OPEN | 통과 |
| TS04 마감 처리 중 | 다른 스레드가 project FOR UPDATE → FAILED, 1초 뒤 커밋 → 후원은 대기 후 PROJECT_NOT_OPEN | 통과 |
| TS05 같은 키 동시 2회 | pledge 1행, 같은 pledgeId, 잔액 1회 차감 | 통과 |
| TS05 같은 키 순차 재전송 | 두 번째 응답 replay=true, 200 | 통과 |
| TS06 진행 중 취소 | refund(CANCEL, DONE) 1, 잔액·remaining 복구, pledge·pledge_benefit CANCELED | 통과 |

TS03 부하 테스트의 50건 중 40건은 benefit 잠금에서 대기한 뒤 BENEFIT_CHANGED로 롤백됐다. 교착이나 정원 초과는 0건이었다.
