# 3.2 유도 데이터 표현 — benefit.remaining (B)

## 무엇을 저장하나
`benefit.remaining` = `capacity − (그 그룹의 GRANTED pledge_benefit 수)`. 원래 `pledge_benefit`을 세면 구할 수 있는 유도 값이지만 **컬럼으로 저장**한다. 정원이 없는 그룹(`capacity IS NULL`)은 `remaining`도 NULL이다.

## 저장하는 이유: 마지막 한 자리 경쟁 (BR-08)
매번 세는 방식이라면 "남은 자리가 있으면 지급"이 `COUNT` 읽기와 `INSERT` 두 단계가 된다. 두 트랜잭션이 동시에 `COUNT = capacity − 1`을 읽고 둘 다 INSERT하면 정원을 넘는다. 이를 막으려면 SERIALIZABLE 격리나 별도 잠금 행이 필요하다.

`remaining`을 저장하면 자리 확보가 **조건부 UPDATE 한 문장**으로 끝난다.

```sql
UPDATE benefit SET remaining = remaining - 1
 WHERE project_id = :p AND min_amount = :m AND remaining > 0;   -- 0행 → BENEFIT_CHANGED
```

- 행 잠금과 조건 검사가 한 문장 안에서 원자적으로 일어난다. 먼저 잠근 트랜잭션이 커밋할 때까지 다음 트랜잭션은 기다렸다가 갱신된 값으로 조건을 다시 평가한다(READ COMMITTED의 재평가).
- 후원 확정은 이 UPDATE 전에 `SELECT … FOR UPDATE`로 자격 그룹을 `min_amount` 오름차순으로 먼저 잠근다(B.3.4 3단계). 그래서 기다린 쪽은 잠금을 얻은 뒤 `remaining = 0`을 읽고, 계산한 혜택이 사용자가 확인한 것과 달라 BENEFIT_CHANGED(BR-20)로 전체 롤백한다.
- `ck_benefit_capacity`의 `remaining BETWEEN 0 AND capacity` CHECK가 마지막 방어선이다. 코드가 틀려도 음수나 정원 초과는 DB가 거부한다.

취소(B.3.5)는 반대로 `remaining = remaining + 1 … AND capacity IS NOT NULL`로 자리를 돌려준다.

## 정합성 검증: IC-2
공통 문서의 정합성 질의 IC-2가 저장값과 실제 지급 수가 같은지 확인한다. 0행이면 정상이다.

```sql
SELECT b.project_id, b.min_amount, b.capacity, b.remaining,
       COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED') AS granted
  FROM benefit b
  LEFT JOIN pledge_benefit pb ON pb.project_id = b.project_id AND pb.min_amount = b.min_amount
 WHERE b.capacity IS NOT NULL
 GROUP BY b.project_id, b.min_amount, b.capacity, b.remaining
HAVING b.capacity <> b.remaining + COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED');
```

B의 통합 테스트(`PledgeIntegrationTest`)는 매 테스트 끝에 IC-1·IC-2·IC-3을 실행해 0행인지 확인한다. TS-03(동시 50건) 이후에도 0행이었다.

## 다른 유도 값은 저장하지 않음
- **모금액·후원자 수**: `pledge`를 집계한다(`v_project_progress`, 목록의 스칼라 서브쿼리). `ix_pledge_project_status INCLUDE(amount)` 덕분에 Index Only Scan으로 충분히 빠르다(4.3). 판정 후에는 D가 저장하는 `project.confirmed_amount`를 쓴다.
- 장단점 비교는 7장 `07-redundancy-b.md` 참고.
