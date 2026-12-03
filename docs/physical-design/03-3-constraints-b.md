# 3.3 일반 제약조건 설계 — B 담당 규칙 (B)

| 규칙 | 내용 | 구현 위치 | 방식 |
|---|---|---|---|
| BR-05 | 한 프로젝트에서 혜택 그룹의 최소 금액은 겹치지 않는다 | `pk_benefit (project_id, min_amount)` | PK. 편집 API는 PK 위반을 `INVALID_INPUT`("같은 최소 금액의 혜택 그룹이 있습니다.")으로 바꾼다 (`BenefitEditService`) |
| BR-06 | 후원 금액은 1,000원 이상 | `ck_pledge_amount (amount >= 1000)` + `PledgeRequest @Min(1000)` + 화면 입력 검사 | CHECK + Bean Validation + zod |
| BR-07 | 혜택 지급 방식은 누적형(CUMULATIVE) / 택1형(SINGLE) | `ck_project_policy` + `BenefitCalculator.target` | CHECK + 서비스(순수 함수, 단위 테스트 8개) |
| BR-08 | 선착순 정원을 넘겨 지급하지 않는다 | `ck_benefit_capacity`, 조건부 `UPDATE … AND remaining > 0` | CHECK + 조건부 UPDATE (3.2) |
| BR-18 | 후원이 붙은 혜택 그룹은 삭제 불가, 편집은 DRAFT에서만 | `fk_pledge_benefit_benefit ON DELETE RESTRICT` + `BenefitEditService` 상태 검사 | FK + 서비스 (`INVALID_STATE`) |
| BR-20 | 확인 화면에서 본 혜택과 실제 지급 혜택이 다르면 확정하지 않는다 | `PledgeTxService.pledge` 4단계 | 서비스: 잠근 행으로 다시 계산한 target ≠ `expectedMinAmounts` → `BENEFIT_CHANGED` + `details.preview`, 전체 롤백 / 화면: 바뀐 혜택을 강조하고 다시 확정 |
| 후원·혜택 같은 프로젝트 | pledge_benefit의 혜택 그룹은 그 후원의 프로젝트 것이어야 한다 | `uq_pledge_pledge_project` + 두 복합 FK가 `project_id` 공유 | FK (3.1) |
| 취소 상태 일관성 | CANCELED ↔ canceled_at 있음 | `ck_pledge_canceled` | CHECK |

## 무결성 요구(SIR) 대응

| SIR | B에서 맡는 부분 | 구현 |
|---|---|---|
| SIR-01 | 후원 확정이 후원·혜택·자리·결제·원장을 한 번에 반영 | `PledgeTxService.pledge` 단일 `@Transactional`. 잔액 부족 등 어느 단계든 실패하면 전체 롤백 (TS-02: pledge 0행, remaining·잔액 그대로) |
| SIR-02 | 후원 취소가 상태·자리·환불을 한 번에 반영 | `CancelTxService.cancel` 단일 트랜잭션 (TS-06) |
| SIR-07 | 같은 요청이 두 번 처리되지 않음 | `Idempotency-Key` + `request_key` 선점(C의 `IdempotencyService`). 같은 키 재전송은 첫 결과를 `replay=true`로 돌려줌 (TS-05) |
| SIR-11 | 같은 프로젝트 후원끼리 교착 없음 | 혜택 그룹을 `min_amount` 오름차순으로 `FOR UPDATE` (4.5) |

## 화면 쪽 재확인
- 후원 확인 화면은 확정 요청에 `expectedMinAmounts`(화면에서 본 혜택)를 함께 보낸다. 서버가 BENEFIT_CHANGED를 돌려주면 "선착순 마감으로 받을 혜택이 바뀌었습니다, 차감액 0원" 경고와 바뀐 그룹 강조를 보여 주고, 새 요청 키로 다시 확정하게 한다.
- 네트워크 오류·BUSY 때는 **같은 요청 키**로 재시도하므로 두 번 결제되지 않는다.
