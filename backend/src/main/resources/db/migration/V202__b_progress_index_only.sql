-- [B] v_project_progress 가 ix_pledge_project_status 만으로 계산되도록 COUNT 대상을 바꾼다.
-- COUNT(pl.pledge_id) 는 pledge_id 가 인덱스에 없어 힙을 읽는다 → COUNT(pl.project_id) 는 인덱스 키라 Index Only Scan.
-- LEFT JOIN 에서 후원이 없으면 pl.project_id 도 NULL 이므로 결과는 같다. (물리적 설계서 04-3-indexes-b 참고)
CREATE OR REPLACE VIEW v_project_progress AS
SELECT p.project_id,
       COALESCE(SUM(pl.amount) FILTER (WHERE pl.status = 'PAID'), 0) AS raised_amount,
       COUNT(pl.project_id)     FILTER (WHERE pl.status = 'PAID')     AS supporter_count
  FROM project p LEFT JOIN pledge pl ON pl.project_id = p.project_id
 GROUP BY p.project_id;
