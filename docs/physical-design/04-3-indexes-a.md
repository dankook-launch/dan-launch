# 4.3 인덱스 선택과 실행 계획 - A

PostgreSQL 16.16, UTF8/Asia-Seoul, 새 적재 후 VACUUM ANALYZE, 기본 planner 설정에서 실행했다. 초기/1년/3년 정확한 행 수는 4.4절과 같다. 같은 연결 조건으로 5회 순차 측정한 중앙값이며 부하 시험·운영 SLA가 아니다. enable_seqscan을 끄거나 결과를 인덱스 사용으로 강제하지 않았다.

| 설계 인덱스 | 대상 API/질의 | 선택 이유 |
|---|---|---|
| ux_team_member_active | 팀 권한 active_member | 동일 팀·회원 ACTIVE 유일성, 권한 조건 |
| ux_team_member_leader | 정산/위임 current_leader | 팀별 ACTIVE 대표 최대 1명 |
| ix_team_member_member_active | 내 팀 my_teams | 활동 팀만 회원 기준 |
| ix_project_team | 팀 프로젝트 team_projects | 팀별 조회 |
| ix_project_approved_start | 시작 배치 start_candidates | APPROVED만 시작 시각순 |
| ux_review_pending | 결정 pending_project | 프로젝트당 미결정 1건 |
| ix_review_pending_at | 관리자 pending_list | 미결정 요청 시각순 |
| ix_notice_project_created | 소식 notices | 프로젝트별 최신순 |

## 실제 선택 결과

| 질의 | 초기 ms | 1년 ms | 3년 ms | 초기 실제 인덱스 |
|---|---|---|---|---|
| active_member | 0.124 | 0.11 | 0.1 | ix_team_member_member_active |
| current_leader | 0.159 | 0.121 | 0.127 | ux_team_member_leader |
| my_teams | 0.114 | 0.152 | 0.173 | ix_team_member_member_active |
| team_projects | 0.153 | 0.186 | 0.224 | ix_project_team |
| start_candidates | 0.146 | 0.259 | 0.534 | ix_project_approved_start |
| pending_project | 0.193 | 0.139 | 0.161 | 미사용(순차 스캔) |
| pending_list | 0.742 | 1.037 | 1.918 | pk_member |
| notices | 0.301 | 0.304 | 0.282 | ix_notice_project_created, pk_member |

초기 권한 조회는 ux_team_member_active 대신 ix_team_member_member_active를 선택했다. 작은 review 테이블은 pending_project에서 순차 스캔을 선택하며 대기 목록 조인·정렬에도 ix_review_pending_at 사용을 보장하지 않는다. UNIQUE 인덱스의 무결성 역할은 planner 선택과 무관하게 유지된다. 소규모 실측에서 선택되지 않았다는 이유만으로 유일성 인덱스를 제거하지 않는다.

### active_member

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT role FROM team_member WHERE team_id=1 AND member_id=1 AND status='ACTIVE';
```

```text
Index Scan on team_member using ix_team_member_member_active: rows=1, loops=1, total=0.085ms, hit=6, read=0
```

### current_leader

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT member_id FROM team_member WHERE team_id=1 AND role='LEADER' AND status='ACTIVE';
```

```text
Index Scan on team_member using ux_team_member_leader: rows=1, loops=1, total=0.089ms, hit=5, read=0
```

### my_teams

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT team_id FROM team_member WHERE member_id=1 AND status='ACTIVE';
```

```text
Index Scan on team_member using ix_team_member_member_active: rows=1, loops=1, total=0.064ms, hit=6, read=0
```

### team_projects

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM project WHERE team_id=1 ORDER BY project_id DESC;
```

```text
Sort: rows=1, loops=1, total=0.066ms, hit=8, read=0
  Index Scan on project using ix_project_team: rows=1, loops=1, total=0.021ms, hit=5, read=0
```

### start_candidates

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT project_id FROM project WHERE status='APPROVED' AND start_at<=clock_timestamp() ORDER BY start_at,project_id LIMIT 100;
```

```text
Limit: rows=20, loops=1, total=0.11ms, hit=30, read=0
  Incremental Sort: rows=20, loops=1, total=0.106ms, hit=30, read=0
    Index Scan on project using ix_project_approved_start: rows=20, loops=1, total=0.053ms, hit=21, read=0
```

### pending_project

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT review_round FROM review WHERE project_id=1 AND decision IS NULL FOR UPDATE;
```

```text
LockRows: rows=1, loops=1, total=0.109ms, hit=5, read=0
  Seq Scan on review: rows=1, loops=1, total=0.05ms, hit=3, read=0
```

### pending_list

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT project_id,review_round,project_name,team_name,requester_name,requested_at FROM v_review_pending ORDER BY requested_at,project_id;
```

```text
Sort: rows=40, loops=1, total=0.554ms, hit=66, read=0
  Hash Join: rows=40, loops=1, total=0.473ms, hit=63, read=0
    Seq Scan on team: rows=300, loops=1, total=0.062ms, hit=7, read=0
    Hash: rows=40, loops=1, total=0.318ms, hit=56, read=0
      Hash Join: rows=40, loops=1, total=0.299ms, hit=56, read=0
        Seq Scan on project: rows=200, loops=1, total=0.049ms, hit=50, read=0
        Hash: rows=40, loops=1, total=0.111ms, hit=6, read=0
          Merge Join: rows=40, loops=1, total=0.091ms, hit=6, read=0
            Index Scan on member using pk_member: rows=2, loops=1, total=0.015ms, hit=3, read=0
            Sort: rows=40, loops=1, total=0.064ms, hit=3, read=0
              Seq Scan on review: rows=40, loops=1, total=0.036ms, hit=3, read=0
```

### notices

```sql
EXPLAIN (ANALYZE, BUFFERS) SELECT n.notice_id,n.title,n.body,n.created_at,m.name FROM notice n JOIN member m ON m.member_id=n.author_id WHERE n.project_id=1 ORDER BY n.created_at DESC,n.notice_id DESC;
```

```text
Sort: rows=3, loops=1, total=0.148ms, hit=14, read=0
  Merge Join: rows=3, loops=1, total=0.121ms, hit=11, read=0
    Index Scan on member using pk_member: rows=2, loops=1, total=0.013ms, hit=3, read=0
    Sort: rows=3, loops=1, total=0.101ms, hit=8, read=0
      Bitmap Heap Scan on notice: rows=3, loops=1, total=0.057ms, hit=8, read=0
        Bitmap Index Scan using ix_notice_project_created: rows=3, loops=1, total=0.035ms, hit=5, read=0
```

원시 계획·버퍼·5개 표본·DDL SHA256: [a-physical-measurement.json](evidence/a-physical-measurement.json). 재현: `python ops/measurements/a-physical.py --output <새 결과 폴더>`. 스크립트가 새 임시 컨테이너만 만들고 종료하며 기존 앱 DB에 접속하지 않는다.
