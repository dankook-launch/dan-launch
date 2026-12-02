package kr.ac.dankook.launch.settle.refund;

import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.RefundReason;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Phase 0 초안: 공통 V1 및 실제 PostgreSQL을 사용한 검증은 Phase 1에서 수행한다. */
@Repository
public class RefundRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public RefundRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<RefundPayment> findPayment(long paymentId) {
        return jdbc.query("""
                SELECT pay.payment_id, pay.member_id, pay.type, pay.amount, pay.pledge_id,
                       COALESCE(pl.project_id, pay.project_id) AS project_id_resolved
                  FROM payment pay
                  LEFT JOIN pledge pl ON pl.pledge_id = pay.pledge_id
                 WHERE pay.payment_id = :paymentId
                """, Map.of("paymentId", paymentId), (rs, rowNum) -> new RefundPayment(
                rs.getLong("payment_id"), rs.getLong("member_id"),
                PaymentType.valueOf(rs.getString("type")), rs.getLong("amount"),
                rs.getObject("project_id_resolved", Long.class),
                rs.getObject("pledge_id", Long.class))).stream().findFirst();
    }

    long insertPending(RefundPayment payment, RefundReason reason) {
        // uq_refund_payment 위반은 서비스에서 업무 오류로 변환하고 호출자까지 전파한다.
        Long refundId = jdbc.queryForObject("""
                INSERT INTO refund (payment_id, amount, reason, status)
                VALUES (:paymentId, :amount, :reason, 'PENDING')
                RETURNING refund_id
                """, Map.of("paymentId", payment.paymentId(), "amount", payment.amount(),
                "reason", reason.name()), Long.class);
        if (refundId == null) {
            throw new IllegalStateException("환불 등록 결과 ID가 없습니다.");
        }
        return refundId;
    }

    void markImmediateDone(long refundId) {
        int changed = jdbc.update("""
                UPDATE refund
                   SET status = 'DONE', attempt_count = attempt_count + 1,
                       last_error = NULL, completed_at = clock_timestamp()
                 WHERE refund_id = :refundId AND status = 'PENDING'
                """, Map.of("refundId", refundId));
        if (changed != 1) {
            throw new IllegalStateException("새로 등록한 환불의 완료 처리에 실패했습니다.");
        }
    }
}
