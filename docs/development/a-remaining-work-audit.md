# A 잔여 작업 점검 (2026-12-08)

A 담당 #1·#5·#9·#13·#17은 병합 및 체크 완료다. PR #40·#49는 main, #50은 C의 PR #29 브랜치에 적용됐다. 기존 문서에서 A API 부재·Q3 미구현·PR #40 미병합으로 표시한 부분은 과거 기록이다.

사용자 지시에 따라 다른 담당자에게 구현을 요청하기 전에 가능한 연동 작업을 직접 진행한다. 이번 변경은 demo 로더·환불 실패 주입·17단계 연속 시연·Q3 공간 측정을 제공한다. 요청 전용 PR은 만들지 않는다.

| 열린 항목 | 직접 처리하는 범위 | 확인 근거 |
|---|---|---|
| #8 | 등록비 환불·마감 스케줄러의 실제 A/B/C/D 연동 확인 | FinancialIntegrationTest, ProjectReviewIntegrationTest, ClosingIntegrationTest |
| #12 | 현재 대표 정산·환불 실패 재실행·운영 화면 | SettlementIntegrationTest, RefundBatchIntegrationTest, demo-full 11·15단계 |
| #14 | TS-01~06 및 실제 후원/취소/마지막 자리/코드 표시 | PledgeIntegrationTest, demo-full 8~10·14단계 |
| #15 / PR #29 | demo 선행 조건과 1~17단계 연속 브라우저 자동화 | DemoIntegrationTest, playwright.demo.config.ts |
| #16 | demo 프로필, TS-07~10 집계 및 원문 5명/코드 5개 TS-10 | DemoProfileTest, RewardBulkIntegrationTest 및 운영 원고 |
| #20 | Q3 request_key/reward_batch 초기·1년·3년 공간, 20테이블 취합, TS 종합 기록 | q3-physical-measurement.json, 04-4-total.md, 08-operations.md |

위 표는 구현·검증의 추적표다. 새 변경은 PR 병합 전까지 main 완료로 표시하지 않으며, 기존 C PR #29 자체의 CI·팀 공유·병합은 별도다. 장기 공간 측정은 명시한 합성 분포이며 동일 DB의 전체 20개 테이블 운영 용량 측정으로 확대하지 않는다.

팀원에게 요청할 미확정 API 계약은 현재 발견하지 못했다. 배포 대상 계정·외부 주소·실운영 데이터량 같은 환경 결정은 이 로컬 검증으로 확정하지 않는다. 실제로 해당 환경에 배포할 때 필요한 값만 확인한다.
