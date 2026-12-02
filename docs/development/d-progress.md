# D 작업 진행 기록

갱신: 2026-12-02. 작업 브랜치: `feat/D-03-refund-draft`.
착수 기준: `origin/main`의 `810fc507a35858837a67203d337b71b196b8ff22` (fetch 후 확인).

## 현재 결과

**Phase 0 / #4의 로컬 초안 산출물 준비 완료. 컴파일·실행·DB 연동은 미검증.**
GitHub 이슈 종료·PR·푸시·팀 메시지 전송은 하지 않았다. Phase 1이나 D 전체 완료를 의미하지 않는다.

| #4 작업 | 결과 | 근거 |
|---|---|---|
| 공통 6.3 RefundService 계약 확인 | 완료 | d-phase0-refund-design.md 1절, 공통 포트 그대로 구현 |
| settle/refund 구현 초안 | 작성 완료, 컴파일 전 | RefundServiceImpl, RefundRepository, RefundPayment |
| 공통 7.6 실패 기록 설계 | 완료 | d-phase0-refund-design.md 3~4절; 즉시 환불과 배치 실패 기록 구분 |

추가 준비: AGENTS.md, 저장소 내 실행계획, FaultInjector/기본 구현, 환불 오류 코드, Mockito 단위 테스트 10개.

## 검증 결과

| 항목 | 결과 및 한계 |
|---|---|
| Java 21 문법 파싱 | main 6개 + test 1개, 총 7개 파일 통과. 로컬 JDK 25의 javac parser에 --release 21 사용. 타입 해석·컴파일 아님 |
| 원문 계약 정적 대조 | RefundService 메서드·MANDATORY·원납부자·반환 사유·SQL 컬럼·오류 이름·원장 호출 확인 |
| 작성한 단위 테스트 | 10개, **실행 안 함**. 원납부자, 후원 지갑, 입력/관계/결제 유형, 중복/기타 DB 오류, 원장 실패·고장 주입 검사 |
| Gradle 컴파일/JUnit | **미실행**: backend Gradle wrapper/build 및 A의 common 코드가 아직 없음 |
| PostgreSQL 트랜잭션·동시성 | **미실행**: V1 실행 환경·C 구현·통합 테스트 기반이 아직 없음 |
| 프론트 build/lint | **미실행**: 프론트 골격이 없고 이번 Phase는 UI 변경 없음 |
| IC-1~IC-4·브라우저 시연 | **미실행**: 서비스 미통합 |

## 초안의 구현 경계

- 즉시 환불은 새 환불 등록용이다. 이미 생성한 PENDING/FAILED 환불의 재실행 서비스는 Phase 2에 구현한다.
- 실제 지갑/원장 동작을 D 코드로 대체하지 않았다. C 포트에 위임한다.
- common 포트·V1·빌드·CI·프론트 공용 파일 및 기존 원문은 수정하지 않았다.
- A의 임시 RefundService Bean은 아직 없어 제거하지 않았다. 실제 연결 시 중복 Bean 확인 및 교체 필요.
- 단위 테스트는 Spring 프록시를 거치지 않는다. 통합 테스트에서 MANDATORY·실제 롤백을 검증해야 한다.
- 원장 실패 후 반환되지 않은 refund_id에 실패 행을 남기지 않는다. 즉시 환불 실패는 호출자 전체 롤백, 기존 배치 대상 실패만 별도 트랜잭션으로 기록한다.

## 다음 작업 — Phase 1 / #8

1. 최신 원격 상태를 확인하고 A #1 골격·C #7 서비스·A #5 Fixtures 준비 상태 갱신.
2. 실제 common 코드와 초안의 시그니처 대조, Java 21 환경에서 컴파일 및 단위 테스트 실행.
3. 임시 RefundService가 존재하면 교체. PostgreSQL에서 실제 반환·중복·실패·호출자 후속 실패 롤백 검증.
4. A/B 호출부 연결과 RefundService 인계 커밋 준비.
5. 마감 판정·정산/환불 대상 생성·마감 스케줄러 구현, TS-04 준비.

남은 정책 결정은 d-execution-plan.md의 Q1~Q8을 참조한다. 리워드 정책은 현재 환불 초안과 독립적이다. 리뷰 규칙 차이는 로컬 구현을 막지 않으며 머지 전에 확인한다.
