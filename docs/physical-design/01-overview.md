# 1. 개요

단국 Launch는 교내 팀의 디지털 제품·공연·출판·행사 제작비를 가상 지갑으로 모으는 목표 달성형 펀딩 서비스다. 이 문서는 스키마 설계서 v2.0의 19개 업무 릴레이션을 PostgreSQL 16에 구현한 물리 구조, 제약, 인덱스, 트랜잭션, 권한, 공간 및 운영 근거를 정리한다. 실측과 계획 가정, 병합 구현과 미병합 의존성을 구분한다. 편집 기준일은 2026-12-08이다.

| 담당 | 업무 테이블 | 개수 |
|---|---|---|
| A | member, team, team_member, project, review, notice | 6 |
| B | benefit, pledge, pledge_benefit | 3 |
| C | wallet, payment, transfer, request_key | 4 |
| D | job, refund, settlement, settlement_item, delivery, email_log | 6 |

Flyway 이력과 IDENTITY 시퀀스는 19개 업무 테이블에 포함하지 않는다. V1은 공통 기준으로 보존하며 V101(A 심사 대기 뷰), V201(B 뷰), V202(B 진행률 인덱스 보강)을 추가 적용한다. 인덱스·CHECK/FK·append-only 트리거는 V1과 후속 마이그레이션을 근거로 한다.

## 1.1 구현 환경

| 계층 | 확정 구현·설정 |
|---|---|
| 사용자 | 한국어 PC 브라우저, React SPA |
| 프론트엔드 | React 19.2, TypeScript 5.9, Vite 7.2, React Router 7, TanStack Query 5, Tailwind CSS 4 |
| 빌드 | Node.js 22.21.1(엔진 ≥22.12), npm lockfile, Gradle wrapper |
| 서버 | Java 21, Spring Boot 3.5.16, Spring JDBC NamedParameterJdbcTemplate, Spring Security |
| DB | PostgreSQL 16, UTF8, Asia/Seoul 기준 표시, 8,192B 페이지 |
| 연결·잠금 | HikariCP 최대 10, connection-init-sql lock_timeout 5s, 기본 READ COMMITTED |
| 인증 | 서버 세션 60분, BCrypt, 쿠키·헤더 CSRF, SameSite=Lax |
| 배치 | DB clock_timestamp 비교, 기본 60초 주기, 건별 트랜잭션 |
| 검증 | JUnit·Testcontainers PostgreSQL 16, Vitest, Playwright, GitHub Actions |
| 배포 | Docker Compose, SPA 빌드 결과를 Spring Boot 정적 리소스에 포함 |

Jackson의 Asia/Seoul과 DB 세션 TimeZone은 별개다. TIMESTAMPTZ는 순간을 저장하며 운영 DB·연결의 TimeZone을 확인해야 한다. A 물리 실측 컨테이너는 Asia/Seoul로 설정하고 원시 설정을 증거에 저장했다. SMTP는 실제 발송 대신 email_log 기록으로 모의한다. 외부 결제 게이트웨이를 사용하지 않는다.

## 1.2 시스템 구성

```text
PC 브라우저 / React SPA
        | HTTPS 운영 / 개발 Vite proxy
        v
Spring Security 세션 + CSRF → REST Controller → 업무 Service
                                 A 회원·팀·프로젝트
                                 B 혜택·후원
                                 C 지갑·결제·원장
                                 D 마감·환불·정산·리워드
        | Spring JDBC / HikariCP 10 / 업무 트랜잭션
        v
PostgreSQL 16: 19 업무 테이블 + 인덱스 + 뷰 + 제약·트리거
        ^
60초 스케줄러: A 모집 시작 / D 마감·환불·정산
```

금융 변경은 C LedgerService와 D RefundService 포트를 통해 처리한다. 화면의 버튼 노출과 별도로 서버가 현재 ACTIVE 팀원/대표, 프로젝트 상태와 소유권을 검사한다. 상세 근거는 A~D 개별 원고 및 `evidence/` 원시 결과에 연결한다.

## 1.3 편집 기준과 검증 범위

A #1·5·9·13은 병합되었다. 실제 A/B/C/D 통합 테스트 157개 및 브라우저 A 담당 흐름을 통과했다. D PR #40 UI는 격리 checkout에서 검증했으며 main의 미병합 의존성이다. Q3 코드 자동 일괄 배정·C 전체 17단계 자동화는 완료로 표시하지 않는다. 역할별 과거 원고의 당시 미구현 표시는 측정 시점 기록으로 보존하고 현재 상태는 이 절과 `../development/a-integration-verification.md`를 우선한다.
