# 단국 Launch — D 작업 지침

## 기준 문서

이 저장소에서 D 작업을 시작하기 전에 다음 파일의 관련 절을 읽는다.

- `docs/단국Launch_00_기술스택선정_공통개발표준.md`: 공통 계약, 특히 3·5·6.3·7·9·10·11·14·15장.
- `docs/단국Launch_풀스택개발문서_D_마감-환불-정산-리워드.md`: D.1~D.10.
- `docs/development/d-execution-plan.md`: Phase별 실행계획과 미확정 사항.
- `docs/development/d-progress.md`: 실제 완료·미검증·다음 작업.

원문을 그대로 복제한 규칙보다 위 문서를 참조한다. 이 파일은 D의 범위를 정리하며 A/B/C의 역할을 대신하지 않는다. 사용자 명시 지시가 우선한다. 문서와 실제 코드의 차이는 기록하고, 공통 API·스키마를 임의로 바꾸지 않는다.

## 작업 경계

- 담당 요구사항: D-01~D-10. A-08/B-07은 RefundService로 연계.
- D 소유 테이블: job, refund, settlement, settlement_item, delivery, email_log, reward_batch (7개).
- 타 테이블 직접 쓰기 예외: 마감의 project.status·confirmed_amount·judged_at, 목표 미달 환불 완료의 pledge.status=REFUNDED.
- 백엔드는 `backend/src/main/java/kr/ac/dankook/launch/settle/`, 테스트는 대응 `src/test/java/.../settle/`에 작성.
- 프론트는 `frontend/src/features/rewards`, `settlement`, `admin-ops`. 다른 feature는 index.ts 공개 export만 사용.
- `common/`, `shared/`, `app/`, 빌드·배포·CI 기반을 D 편의를 위해 중복 구현하지 않는다. 공통 변경 필요 사항은 별도로 기록한다.
- V1과 이미 머지된 마이그레이션은 수정하지 않는다. V401__d_reward_batch.sql도 이미 머지됐다. D 추가 마이그레이션은 실제 미사용 번호(V402부터 확인)를 사용한다.
- RefundService 임시 구현 제거는 D.2에 명시된 교체 작업이다. 실제 파일이 있을 때 진짜 구현과 함께 제거하고 중복 Bean을 확인한다.

## 구현 규칙

- Java 21 / Spring Boot 3.5.x / Spring JDBC / PostgreSQL 16 / Flyway. JPA·Lombok 사용하지 않음.
- 모든 잔액 변경·지갑 잠금은 C의 LedgerService에 위임. 정산은 moveAll(List<TransferCommand>).
- 즉시 환불은 MANDATORY로 A/B 호출자 트랜잭션에 참여한다. 서비스에서 예외를 삼키고 성공을 반환하지 않는다.
- 배치 환불은 건별 트랜잭션, 실패 기록은 업무 롤백 후 REQUIRES_NEW. 같은 객체 내부 호출만으로 새 트랜잭션이 열린다고 가정하지 않는다.
- 전역 잠금 순서: request_key → team → project → review/pledge → benefit(금액순) → refund/settlement → wallet(ID순) → transfer.
- 시간 비교·완료 시각은 DB clock_timestamp(). 금액은 원 단위 정수, 수수료는 BigDecimal과 FLOOR.
- API·DTO·상태 코드·testid는 원문 계약 유지. 실제 SMTP 없이 email_log 모의 발송 기록.
- 문서의 정책 충돌은 실행계획의 결정 목록에 남긴다. 제안을 합의된 요구사항으로 취급하지 않는다.

## 진행과 검증

- Phase 0 #4 → Phase 1 #8 → Phase 2 #12 → Phase 3 #16 → Phase 4 #20 기준으로 진행.
- 각 기능은 SQL/서비스 → API 및 테스트 → 화면 → 실제 연결 확인 순서. 순수 서비스인 즉시 환불에는 별도 공개 API를 만들지 않는다.
- 선행 코드가 없으면 명세 기반 초안·Fake 단위 테스트로 진행할 수 있다. 공통 계약의 가짜 운영 구현을 저장소에 추가하지 않는다.
- 검증 가능 시 backend에서 `./gradlew test`, frontend에서 `npm run build`, `npm run lint`. 실제 PostgreSQL 16에서 동시성·원자성 검증, IC-1~IC-4 0행, 브라우저 시연이 최종 완료 조건.
- 빌드 기반·선행 서비스·Docker 등 누락으로 실행하지 못한 검증은 미실행으로 기록한다. 정적 검토와 테스트 통과를 구분한다.
- 보고서 근거는 구현과 함께 `docs/physical-design/`에 축적한다. 통합 결과를 추정하여 채우지 않는다.
- 작업 후 d-progress.md에 변경·검증 결과·미해결 사항·다음 작업을 갱신한다.
- 팀 협업 규칙은 README와 PR 템플릿을 확인한다. 기존 지침과 리뷰 규칙의 차이는 머지 전에 확인하며, 이 파일로 새로운 승인 절차를 추가하지 않는다.
- 원격 이슈 댓글·메시지 전송은 사용자 지시 없이 하지 않는다. 부분 완료로 전체 Phase 이슈를 닫지 않는다.

## 최신 완료·운영 기준 (2026-12-09)

- 현재 기능 기준은 main b0acaae 및 docs/development/d-final-handoff.md. 과거 A 부재·Q3/demo 미구현 기록을 현재 차단 사유로 해석하지 않는다.
- Q3는 V301 C 입력 바인딩과 V401 D 결과 저장, REWARD_BULK·savepoint 실패 결과를 사용한다. 일반 환불 실패 기록 패턴과 구분한다.
- 로컬 운영 검증은 ops/runtime/의 전용 Docker 프로젝트만 사용한다. 사용자 시연 DB와 기존 브랜치를 초기화하지 않는다. 외부 운영 서버 완료로 확대하지 않는다.
- 공간 산정은 동일 환경 20테이블 합성 실측과 과거 담당별 취합을 구분한다. 새 실측의 미래 연도는 가정에 따른 데이터 규모이며 실제 연도별 관측이 아니다.
