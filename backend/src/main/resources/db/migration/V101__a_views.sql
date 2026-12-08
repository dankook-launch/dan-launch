-- A-07: administrator pending reviews. Authorization stays in the service/API.
CREATE VIEW v_review_pending AS
SELECT r.project_id, r.review_round, r.requested_at,
       p.name AS project_name, t.name AS team_name, m.name AS requester_name
FROM review r
JOIN project p USING (project_id)
JOIN team t ON t.team_id = p.team_id
JOIN member m ON m.member_id = r.requested_by
WHERE r.decision IS NULL;
