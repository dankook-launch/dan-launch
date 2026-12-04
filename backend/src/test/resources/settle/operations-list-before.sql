-- Frozen reference: main 9e4ce40 before page-first optimization. Test/measurement only.
SELECT p.project_id,p.name,p.judged_at,p.goal_amount,p.confirmed_amount,p.status,
                       COUNT(r.refund_id) FILTER (WHERE r.status='PENDING') AS pending,
                       COUNT(r.refund_id) FILTER (WHERE r.status='DONE') AS done,
                       COUNT(r.refund_id) FILTER (WHERE r.status='FAILED') AS failed,
                       s.settlement_id,s.status AS settlement_status
                  FROM project p LEFT JOIN pledge pl ON pl.project_id=p.project_id
                  LEFT JOIN payment pay ON pay.pledge_id=pl.pledge_id
                  LEFT JOIN refund r ON r.payment_id=pay.payment_id AND r.reason='FUNDING_FAILED'
                  LEFT JOIN settlement s ON s.project_id=p.project_id
                 WHERE p.judged_at IS NOT NULL
                 GROUP BY p.project_id,s.settlement_id
                 ORDER BY p.judged_at DESC,p.project_id DESC LIMIT :size OFFSET :offset
