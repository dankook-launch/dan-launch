#!/usr/bin/env bash
# 라벨 생성 + Phase 0~4 역할별 이슈 등록 (1회 실행)
# 사용: bash .github/setup-github.sh dankook-launch/dan-launch
set -u
REPO="${1:-dankook-launch/dan-launch}"

label() { gh label create "$1" --repo "$REPO" --color "$2" --description "$3" --force >/dev/null && echo "label: $1"; }
label A        1f77b4 "역할 A 회원·개발팀·프로젝트 (@sewoong02)"
label B        2ca02c "역할 B 혜택 그룹·후원 (@donggyu-kang)"
label C        ff7f0e "역할 C 지갑·결제·원장 (@moon4528)"
label D        9467bd "역할 D 마감·환불·정산·리워드 (@uchanni)"
label backend  5319e7 "Spring Boot 백엔드"
label frontend 0e8a16 "React 프론트엔드"
label db       006b75 "스키마·마이그레이션·SQL"
label docs     c5def5 "문서·물리적 설계서"
label blocker  b60205 "늦으면 다른 역할이 막히는 최우선 작업"

declare -A WHO=([A]=sewoong02 [B]=donggyu-kang [C]=moon4528 [D]=uchanni)
declare -A DOC=(
  [A]="docs/단국Launch_풀스택개발문서_A_회원-개발팀-프로젝트.md"
  [B]="docs/단국Launch_풀스택개발문서_B_혜택그룹-후원.md"
  [C]="docs/단국Launch_풀스택개발문서_C_지갑-결제-원장.md"
  [D]="docs/단국Launch_풀스택개발문서_D_마감-환불-정산-리워드.md"
)

# issue ROLE PHASE "제목" "라벨(콤마)" "문서 섹션" "체크리스트(| 구분)"
issue() {
  local role=$1 phase=$2 title=$3 labels=$4 sec=$5 items=$6 body
  body="**역할:** $role (@${WHO[$role]})
**Phase:** $phase (공통 문서 15장 일정)
**문서:** [\`${DOC[$role]}\`](https://github.com/$REPO/blob/main/${DOC[$role]}) — $sec

### 작업
$(echo "$items" | tr '|' '\n' | sed 's/^ */- [ ] /')

### 완료 기준
역할 문서 마지막 절(Definition of Done) 및 PR 템플릿 체크리스트."
  local t="[$role][Phase $phase] $title"
  if ! gh issue create --repo "$REPO" --title "$t" --label "$role,$labels" --assignee "${WHO[$role]}" --body "$body" 2>/dev/null; then
    # 아직 조직 초대를 수락하지 않은 사람은 담당자 지정이 실패한다 → 담당자 없이 생성
    gh issue create --repo "$REPO" --title "$t" --label "$role,$labels" --body "$body"
  fi
}

# ---------- Phase 0 ----------
issue A 0 "모노레포 골격: 백엔드(V1 DDL·common·보안) + 프론트(라우터·레이아웃·공용 UI·API 클라이언트·빈 feature)" "blocker,backend,frontend,db" "A.2 Phase 0, 공통 4~6장·9장" \
  "docker-compose.yml, backend(build.gradle, application.yml) 생성|V1__baseline.sql 커밋(공통 5장 그대로)|common/ code·error·port·security·web·config (공통 6장)|frontend Vite+React 골격, app/router·queryClient·providers|shared/ api·auth·layout·ui·lib, index.css 테마|features/* 빈 폴더·routes.tsx|README 실행 순서 검증"
issue B 0 "프롬프트 숙지, API 타입 초안, 화면 와이어" "frontend" "B.1 담당 범위, B.4·B.5" \
  "B 문서 Part 1·Part 2 숙지|features/explore·pledge·my-pledges·benefit api.ts 타입 초안|탐색·상세·후원 확인·내 후원·혜택 편집기 와이어"
issue C 0 "포트 구현 초안 (WalletService·PaymentService·LedgerService·IdempotencyService)" "backend" "C.2" \
  "공통 6.3 포트 인터페이스 확인|wallet/ 패키지 구현 초안|잠금 순서(공통 7.2) 반영 설계"
issue D 0 "RefundService 초안" "backend" "D.2" \
  "공통 6.3 RefundService 계약 확인|settle/refund 구현 초안|실패 기록 패턴(공통 7.6) 설계"

# ---------- Phase 1 ----------
issue A 1 "인증 API·화면, 팀 API·화면, TeamAuthorization, Fixtures" "backend,frontend" "A.3·A.4·A.5, A.3.3" \
  "회원가입·로그인·로그아웃 API + /signup·/login 화면|팀·팀원·대표 위임 API + /teams/:id 화면|TeamAuthorization 구현 (B·D 사용)|test support/Fixtures 제공"
issue B 1 "혜택 편집기, 탐색·상세 API·화면, BenefitCalculator" "backend,frontend" "B.2·B.3·B.4·B.5" \
  "BenefitCalculator 순수 함수 + 단위 테스트|혜택 그룹 편집 API + 편집기 화면|프로젝트 탐색·상세 API + /projects, /projects/:id 화면"
issue C 1 "포트 4종 + 테스트 기반(4일차까지 머지), 충전 API·지갑 화면·잔액 칩" "blocker,backend,frontend" "C.2·C.3·C.5, 공통 11.1" \
  "WalletService·PaymentService·LedgerService·IdempotencyService 구현 (4일차까지 머지)|support/IntegrationTestSupport, Concurrency|충전 API(멱등성) + /me/wallet 화면|헤더 잔액 칩"
issue D 1 "RefundService(5일차까지 머지), 마감 판정" "blocker,backend" "D.2·D.3" \
  "RefundService 구현 (5일차까지 머지)|마감 판정 (D-01) + 스케줄러"

# ---------- Phase 2 ----------
issue A 2 "프로젝트 편집·심사 요청·관리자 심사·모집 시작·소식 (API + 화면)" "backend,frontend" "A.3·A.4·A.5" \
  "프로젝트 작성·편집 API + /manage/projects/:id|심사 요청(등록비) API·화면|관리자 심사(승인·보완·반려) + /admin/reviews/:id|모집 시작 스케줄러|소식 API·화면"
issue B 2 "후원 확인·확정·결과, 취소, 내 후원 (API + 화면)" "backend,frontend" "B.3·B.4·B.5" \
  "후원 확정 API(멱등성·잠금 순서) + /projects/:id/pledge|후원 취소 API (RefundService 사용)|/me/pledges 화면"
issue C 2 "거래 내역, 플랫폼 수입, CI·Dockerfile" "backend,frontend" "C.3·C.5·C.6, 공통 12장" \
  "거래 내역 API·화면|/admin/revenue API·화면|.github/workflows/ci.yml (backend test + npm build + lint)|Dockerfile, docker-compose.prod.yml"
issue D 2 "환불 배치·정산, 운영 화면" "backend,frontend" "D.3·D.4·D.5" \
  "목표 미달 환불 배치 + 실패 재실행|정산(FEE·PAYOUT)|/admin/operations 운영 화면"

# ---------- Phase 3 ----------
issue A 3 "TS-11·12, 통합 버그 수정" "backend,frontend" "A.6" \
  "TS-11·TS-12 테스트|13장 시연 1·3~7·12·17단계 통합 확인|통합 버그 수정"
issue B 3 "TS-01~06" "backend" "B.6" \
  "TS-01~TS-06 테스트 (동시성: Concurrency 사용)|13장 시연 8~10·14단계 확인"
issue C 3 "E2E(13장), 배포 리허설" "frontend" "C.6·C.7" \
  "Playwright frontend/e2e/demo.spec.ts (13장 1~17단계)|배포 리허설 (docker compose prod)"
issue D 3 "리워드·정산·정합성 화면, 시연 데이터, TS-07~10" "backend,frontend,db" "D.5·D.6·D.8" \
  "리워드 지급 화면·API|정산 결과·정합성(/admin/integrity) 화면|시연 데이터 로더(demo 프로필)|TS-07~TS-10"

# ---------- Phase 4 ----------
issue A 4 "물리적 설계서·응용프로그램 설계서 갱신 편집" "docs" "A.7, 공통 14장" \
  "01-overview, 02-standards, 03-x-a, 04-x-a, 05-views-a, 06-security-a|전체 원고 편집(표지·목차)|응용프로그램 설계서 1.1절 갱신"
issue B 4 "물리적 설계서 담당 섹션 + EXPLAIN" "docs,db" "B.7, 공통 14장" \
  "03-1/03-2/03-3-b, 04-1/04-3/04-4/04-5-b, 05-views-b, 07-redundancy-b|인덱스 EXPLAIN (ANALYZE) 결과"
issue C 4 "교차표·4.2·6장" "docs,db" "C.8, 공통 14장" \
  "4.1 통합 트랜잭션/릴레이션 교차표|04-2-file-organization|06-security-c (DB 역할·권한)|자기 테이블 섹션"
issue D 4 "디스크 합계·8장" "docs,db" "D.9, 공통 14장" \
  "4.4 디스크 공간 합계|08-operations (백업·복구, 정합성, TS 결과 종합)|자기 테이블 섹션"

echo "done"
