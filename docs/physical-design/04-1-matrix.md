# 4.1 통합 트랜잭션/릴레이션 교차표

20개 업무 릴레이션 전체를 포함한다. R=읽기, I=삽입, U=수정, D=삭제, (S)=FOR SHARE, (X)=FOR UPDATE. 상위 업무 행에는 포트 호출로 발생하는 쓰기도 포함한다. 이것이 다른 역할의 테이블을 직접 수정해도 된다는 뜻은 아니다. C 원장 잠금은 LedgerService에서만 한다.

출처: 공통 6.3·7·14장, A 상세 A.3~A.4, B의 04-1-transactions-b.md, C 실제 구현, D 상세 D.2~D.4. 2026-12-08 A 원고와 실제 통합 검증으로 A 행을 대조했다. #13 실제 가입·심사·후원·정산·출시·리워드 연동은 통과했으며, D UI는 main에 병합되었고 Q3 일괄 코드 배정은 이번 구현 대상이다. C 전체 17단계 자동화는 후속 작업이다.

| 트랜잭션 | member | team | team_member | project | review | notice | benefit | pledge | pledge_benefit | wallet | payment | transfer | request_key | job | refund | settlement | settlement_item | delivery | email_log | reward_batch |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| A 가입 | I |  |  |  |  |  |  |  |  | I |  |  |  |  |  |  |  |  |  |  |
| A 팀 생성 |  | I | I |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| A 팀원 추가·제거·대표 위임 | R | R(X) | R I U |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| A 프로젝트 작성·수정 |  | R(X) | R | R I U(X) |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| A 심사 요청·등록비 |  | R(X) | R | R U(X) | I |  | R |  |  | R U(X) | I | I |  |  |  |  |  |  |  |  |
| A 심사 승인·보완 | R |  |  | R U(X) | R U |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| A 심사 반려·등록비 반환 | R |  |  | R U(X) | R U |  |  |  |  | R U(X) | R | I |  |  | I U |  |  |  |  |  |
| A 모집 시작 |  |  |  | R U(X) |  |  |  |  |  | R I |  |  |  |  |  |  |  |  |  |  |
| A 소식 작성 |  | R(X) | R | R(X) |  | I |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| A 출시 등록 |  | R(X) | R | R U(X) |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  |
| B 목록 |  | R |  | R |  |  |  | R |  |  |  |  |  |  |  |  |  |  |  |  |
| B 상세·혜택 미리보기 |  | R | R | R |  |  | R | R |  |  |  |  |  |  |  |  |  |  |  |  |
| B 후원 미리보기 |  |  |  | R |  |  | R |  |  | R |  |  |  |  |  |  |  |  |  |  |
| B 혜택 편집 |  |  | R | R(X) |  |  | R D I |  |  |  |  |  |  |  |  |  |  |  |  |  |
| B 후원 확정 | R |  |  | R(S) |  |  | R U(X) | I | I | R U(X) | I | I | I R U |  |  |  |  |  |  |  |
| B 후원 결과 |  |  |  | R |  |  | R | R | R | R |  |  |  |  |  |  |  |  |  |  |
| B 후원 취소 |  |  |  | R(S) |  |  | R U(X) | R U(X) | R U | R U(X) | R | I | I R U |  | I U |  |  |  |  |  |
| B 내 후원 |  |  |  | R |  |  | R | R | R |  | R |  |  |  | R |  |  | R |  |  |
| C 충전 |  |  |  |  |  |  |  |  |  | R U(X) | I R | I | I R U |  |  |  |  |  |  |  |
| C 잔액·지갑 ID |  |  |  |  |  |  |  |  |  | R |  |  |  |  |  |  |  |  |  |  |
| C 회원 거래 내역 |  |  |  | R |  |  |  | R |  | R | R | R |  |  | R | R |  |  |  |  |
| C 관리자 수입 |  |  |  | R |  |  |  | R |  | R | R | R |  |  | R | R |  |  |  |  |
| C 실패 요청 기록 (별도 TX) |  |  |  |  |  |  |  |  |  |  |  |  | I |  |  |  |  |  |  |  |
| D 마감 판정·대상 생성 |  |  |  | R U(X) |  |  |  | R |  |  | R |  |  | I U | I | I |  |  |  |  |
| D 환불 실행·재실행 |  |  |  | R |  |  |  | R U |  | R U(X) | R | I |  | I U | R U(X) |  |  |  |  |  |
| D 정산 실행·재실행 |  | R(X) | R | R(X) |  |  |  | R |  | R U(X) | R | I |  | I U |  | R U(X) | I |  |  |  |
| D 리워드 배정·직접 지급 | R |  | R | R |  |  | R | R | R |  |  |  |  |  |  |  |  | R I U | I |  |
| D 리워드 재발송 | R |  | R | R |  |  |  |  |  |  |  |  |  |  |  |  |  | R U(X) | I |  |
| D 운영 조회 | R |  |  | R |  |  |  |  |  |  | R | R |  | R | R | R | R |  |  |  |
| D IC-1~4 검사 |  |  |  | R |  |  | R | R | R | R |  | R |  |  |  | R | R |  |  |  |

공통 피크 가정은 목록 200/분, 상세 300/분, 후원 확정 30/분, 충전 20/분, 마감 배치 1분 주기다. 나머지 행의 실제 빈도는 미측정이다. B의 상세 빈도는 B 보고서의 가정이며 운영 로그로 검증한 수치가 아니다. C의 질의 조건·정렬·인덱스 및 실측 계획은 04-1-transactions-c.md, 04-3-indexes-c.md를 참고한다.

D의 프로젝트 판정 필드와 환불 완료 후 pledge.status 변경은 공통 문서에 명시된 소유권 예외다. team·payment·notice·transfer·settlement_item·email_log의 UPDATE/DELETE는 이 표에 허용하지 않는다. benefit의 DELETE는 DRAFT 혜택 교체에 한정한다.


Q3 별도 행은 신규 결과 테이블까지 포함한다. C 선점과 D 업무는 별도 TX이며 업무의 성공/실패 확정은 요청 키 잠금을 유지한다.

| Q3 작업 | 읽기/잠금 | 쓰기 |
|---|---|---|
| C 입력 선점 | request_key R | request_key I |
| D 코드 일괄 배정 | member R, team R(S), team_member R, project R(S), benefit R, pledge R(X), pledge_benefit R(X), request_key R(X), delivery R, reward_batch R | request_key U, delivery I, email_log I, reward_batch I |
