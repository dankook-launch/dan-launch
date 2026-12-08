# 4.1 트랜잭션과 접근 빈도 - A

R=읽기, I=삽입, U=수정, X=FOR UPDATE. C/D 테이블 쓰기는 포트 호출의 결과이며 A가 직접 갱신하지 않는다. 전체 19열 교차표는 `04-1-matrix.md`다.

| 업무 | A 접근 | 포트 영향 | 빈도 계획 가정 |
|---|---|---|---|
| 가입 | member I | C wallet I, 한 TX | 1,500/년 |
| 로그인·현재 사용자 | member R | 세션 저장, DB 업무 변경 없음 | 피크 10/분 |
| 팀 생성 | team I, team_member I | 없음 | 100/년 |
| 팀원 추가·탈퇴·제거·위임 | member R, team R(X), team_member R/I/U | 없음 | 가입 이력 400/년, 나머지 피크 5/분 |
| 프로젝트 생성·저장 | team R(X), team_member R, project I/R/U(X) | 없음 | 신규 200/년, 수정 피크 10/분 |
| 심사 요청 | team R(X), team_member R, project R/U(X), review I | benefit R, C payment/transfer I, wallet U | 260/년 |
| 심사 결정 | member R, project R/U(X), review R/U(X) | 반려 시 D refund I/U, C wallet U/transfer I | 260/년 |
| 모집 시작 | project R/U(X), SKIP LOCKED | C wallet I | 60초 주기, 후보 최대 100/회 |
| 소식 작성 | team R(X), team_member R, project R(X), notice I | 없음 | 600/년 |
| 소식 조회 | project R, team_member R(비공개), notice/member R | 없음 | 피크 20/분 |
| 출시 등록 | team R(X), team_member R, project R/U(X) | 없음 | 성공률 65% 가정 130/년 |

연간 신규 수는 공통 14.1 가정이며 실사용 로그가 아니다. 피크 수치는 A 화면 용량 계획용 가정으로 부하 시험 결과가 아니다. 심사 이력·팀 가입 이력은 누적하며 조회 정렬을 인덱스로 지원한다. 로그인 실패·권한 거부는 업무 테이블 변경을 만들지 않는다.
