# 7. 통제된 중복 검토 — B 담당 (B)

B 영역에서 정규형을 벗어나 의도적으로 중복을 둔 곳은 두 군데다. 둘 다 "동시에 정확해야 하는 값"이나 "나중에 바뀌면 안 되는 기록"을 위해서다.

## 1) benefit.remaining (남은 자리)

| 항목 | 내용 |
|---|---|
| 중복 내용 | `capacity − COUNT(pledge_benefit WHERE status='GRANTED')`로 구할 수 있는 값을 저장 |
| 얻는 것 | 선착순 자리 확보를 조건부 UPDATE 한 문장으로 원자적으로 처리(BR-08, 3.2). 상세·미리보기에서 "남은 자리 n"을 행 하나만 읽어 표시(집계 불필요). SERIALIZABLE이나 별도 카운터 테이블이 필요 없음 |
| 치르는 것 | 후원·취소 때마다 같은 행 UPDATE → 인기 그룹에 쓰기가 몰림(그룹 단위 직렬화). 저장값과 실제 지급 수가 어긋날 위험 |
| 위험 통제 | ① 값을 바꾸는 코드는 `PledgeRepository.takeSeat` / `releaseSeat` 두 곳뿐이고, 둘 다 pledge_benefit INSERT·CANCELED와 같은 트랜잭션 안에 있다. ② `ck_benefit_capacity`로 0 ≤ remaining ≤ capacity를 강제한다. ③ IC-2 정합성 질의를 테스트마다, 운영에서는 D의 정합성 화면에서 실행한다. ④ fillfactor 80으로 HOT 갱신을 유도해 잦은 UPDATE의 부담을 줄인다 |
| 결론 | **유지.** 쓰기 집중은 그룹 단위라 프로젝트 전체가 직렬화되지 않는다. TS-03 부하(동시 50건)에서 379 ms 안에 정확히 처리됐다 |

## 2) pledge_benefit 스냅샷 (후원 시점의 지급 혜택)

| 항목 | 내용 |
|---|---|
| 중복 내용 | 어떤 혜택이 지급되는지는 원래 `pledge.amount` + `project.benefit_policy` + `benefit` 목록으로 매번 계산할 수 있다(`BenefitCalculator`). 그 결과를 후원 시점에 행으로 저장 |
| 얻는 것 | **선착순 결과를 보존**한다. 정원 그룹은 "그때 자리가 있었는지"에 따라 결과가 달라서 나중에 다시 계산할 수 없다. 리워드 발송(D-07)이 `ix_pledge_benefit_group`으로 그룹별 대상을 바로 찾는다. 내 후원 화면이 계산 없이 지급 혜택·발송 상태를 보여 준다. `delivery`가 `(pledge_id, project_id, min_amount)`를 FK로 참조할 대상이 생긴다 |
| 치르는 것 | 후원당 평균 1.75~2.2행 추가(연 28,000행, 약 3 MB, 4.4). 취소 때 상태를 함께 바꿔야 함 |
| 위험 통제 | 복합 FK 두 개가 `project_id`를 공유해 후원과 혜택 그룹의 프로젝트가 같음을 보장한다(3.1). 혜택 그룹은 DRAFT에서만 편집되고, 후원이 붙은 그룹은 FK RESTRICT로 지울 수 없어 스냅샷이 가리키는 그룹이 사라지지 않는다. 혜택 이름·설명은 복사하지 않고 benefit을 조인한다. 모집 시작 후에는 편집이 막혀 바뀌지 않기 때문이다 |
| 결론 | **유지.** 사실상 중복이 아니라 "선착순 판정 결과"라는 독립된 사실의 기록이다 |

## 중복하지 않기로 한 것

| 후보 | 결정 | 이유 |
|---|---|---|
| `project.raised_amount` / `supporter_count` 컬럼 | 저장 안 함 | 저장하면 후원마다 project 행을 UPDATE해야 한다. 그러면 후원끼리 쓰는 FOR SHARE가 FOR UPDATE가 되어 같은 프로젝트 후원이 전부 직렬화된다(4.5). `ix_pledge_project_status` Index Only Scan으로 집계해도 0.3 ms 수준이다(4.3) |
| 판정 후 모금액 | 저장 (D 담당 `confirmed_amount`) | 판정 이후 환불로 PAID가 줄어도 "확정된 모금액"은 고정돼야 하는 업무 사실이라 D가 저장한다 |
| pledge_benefit에 혜택 이름 복사 | 안 함 | 모집 시작 후 혜택 편집이 막혀 있어 이름이 바뀌지 않는다. 조인 비용이 PK 조회 한 번이라 작다 |
