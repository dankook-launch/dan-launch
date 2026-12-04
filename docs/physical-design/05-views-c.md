# 5 사용자 뷰 — C

물리 VIEW를 추가하지 않고 WalletQueries의 매개변수화 질의를 사용한다. 회원 ID는 세션 LoginMember에서 얻으며 쿼리 파라미터로 다른 회원을 지정할 수 없다. 데이터 범위를 먼저 wallet.member_id로 제한한다.

| 사용자 | API | SQL 구성 |
|---|---|---|
| 로그인 회원 | GET /api/me/wallet | member_id UNIQUE로 wallet_id/balance 조회 |
| 로그인 회원 | GET /api/me/wallet/transfers | my → 입금/출금 UNION ALL → SUM(delta) OVER(transfer_id) → 기간/유형 필터 → 원인 결제·환불·정산의 프로젝트명 LEFT JOIN → 최신순 페이지 |
| 관리자 | GET /api/admin/revenue | 플랫폼 지갑 방향 거래의 REG_FEE − REFUND + FEE 집계, 전체 누적과 지갑 잔액 같은 SQL 비교, 원거래 페이지 |

거래 응답은 transferId,type,occurredAt,delta,balanceAfter,projectName이다. 수입은 from,to,regFee,regFeeRefund,successFee,net,platformBalance,allTimeNet,consistent,items를 반환한다. 요약은 기간 전체 수입을 보여 주고 유형 필터는 원거래 목록에 적용한다. 관리자 접근은 Spring Security의 /api/admin/** 규칙을 따른다.

재현 가능한 실제 SQL은 scripts/c-explain.sql, API SQL 원본은 WalletQueries.java다. YYYY-MM-DD 기간은 Asia/Seoul 자정부터 종료 다음 날 자정 전까지다. 페이지는 0부터 시작하고 size는 1~100만 허용한다.
