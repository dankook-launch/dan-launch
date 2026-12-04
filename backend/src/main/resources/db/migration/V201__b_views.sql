-- [B] 후원자 뷰: 프로젝트별 유효 후원액(PAID 합계)과 후원자 수 (B.7, 설계서 5장)
-- 사용처: GET /api/projects/{projectId} (B-02 상세)
CREATE VIEW v_project_progress AS
SELECT p.project_id,
       COALESCE(SUM(pl.amount) FILTER (WHERE pl.status = 'PAID'), 0) AS raised_amount,
       COUNT(pl.pledge_id)     FILTER (WHERE pl.status = 'PAID')     AS supporter_count
  FROM project p LEFT JOIN pledge pl ON pl.project_id = p.project_id
 GROUP BY p.project_id;
