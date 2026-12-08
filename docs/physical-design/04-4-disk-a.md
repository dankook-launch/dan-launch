# 4.4 디스크 공간 계산·실측 - A

공통 14.1의 초기+연간 증가×연수로 0·1·3년을 적재했다. 새 PostgreSQL 16.16 컨테이너의 독립 DB에 실제 마이그레이션을 적용하고 합성 A 데이터만 넣었다. 서비스·금융 정합성 시연 자료가 아니다. 비밀번호는 60바이트 합성 문자열, 부서는 20% NULL, team_member는 25% LEFT이며 팀마다 대표 1명이다. 프로젝트는 DRAFT 70%, IN_REVIEW 20%, APPROVED 10%; 긴 본문·한국어 이름의 정확한 길이는 fixture와 컬럼별 avg_stored_bytes/null_fraction에 있다. 기존 금융 DB는 수정하지 않았다.

| 테이블 | 초기/1년/3년 행 | 평균 행 B | 모델 행 B | fillfactor | 페이지당 행 | 초기 모델 힙 B | 초기 실제 힙 B |
|---|---|---|---|---|---|---|---|
| member | 5000 / 6500 / 9500 | 179.07 | 176 | 100 | 45 | 917504 | 933888 |
| team | 300 / 400 / 600 | 160.00 | 160 | 100 | 49 | 57344 | 57344 |
| team_member | 1200 / 1600 / 2400 | 64.50 | 64 | 100 | 120 | 81920 | 90112 |
| project | 200 / 400 / 800 | 1514.74 | 1504 | 80 | 4 | 409600 | 409600 |
| review | 260 / 520 / 1040 | 87.99 | 88 | 100 | 88 | 24576 | 24576 |
| notice | 600 / 1200 / 2400 | 791.88 | 784 | 100 | 10 | 491520 | 491520 |

모델 행=ceil((24+측정한 컬럼 평균 바이트 합)/8)×8, 페이지당 행=floor(8168×fillfactor/100/(모델 행+4)), 힙=ceil(행 수/페이지당 행)×8192. 평균 컬럼 크기를 측정해 보정한 모델이며 독립적인 사전 예측은 아니다. 정렬·NULL bitmap·TOAST·페이지 분할의 실제 비용은 원시 실측을 따른다.

| 테이블 | 초기 table B | 초기 indexes B | 초기 total B | 1년 total B | 3년 total B |
|---|---|---|---|---|---|
| member | 966656 | 573440 | 1540096 | 1982464 | 2867200 |
| team | 98304 | 16384 | 114688 | 131072 | 180224 |
| team_member | 122880 | 172032 | 294912 | 352256 | 483328 |
| project | 450560 | 65536 | 516096 | 925696 | 1794048 |
| review | 65536 | 49152 | 114688 | 163840 | 221184 |
| notice | 532480 | 73728 | 606208 | 1146880 | 2203648 |
| A 합계 | - | - | 3186688 | 4702208 | 7749632 |

총 크기는 pg_total_relation_size=pg_table_size+pg_indexes_size이며 FSM/VM/TOAST를 포함한다. 인덱스를 두 번 더하지 않는다. WAL·시퀀스·Flyway 이력·백업·파일시스템 여유는 제외한다. 이 데이터는 장기 MVCC bloat나 운영 갱신 이력을 재현하지 않으므로 실제 운영 용량은 여유와 주기 측정이 필요하다.

## 초기 인덱스 실측

| 테이블 | 인덱스 | B |
|---|---|---|
| member | pk_member | 131072 |
| member | uq_member_email | 442368 |
| team | pk_team | 16384 |
| team_member | ix_team_member_member_active | 40960 |
| team_member | pk_team_member | 65536 |
| team_member | ux_team_member_active | 49152 |
| team_member | ux_team_member_leader | 16384 |
| project | ix_project_approved_start | 16384 |
| project | ix_project_ongoing_cat_end | 8192 |
| project | ix_project_ongoing_end | 8192 |
| project | ix_project_team | 16384 |
| project | pk_project | 16384 |
| review | ix_review_pending_at | 16384 |
| review | pk_review | 16384 |
| review | ux_review_pending | 16384 |
| notice | ix_notice_project_created | 40960 |
| notice | pk_notice | 32768 |

B-tree 근사 항목은 8B+8B 정렬 키+4B 포인터, 리프 채움 90%다. 부분 인덱스는 predicate를 만족하는 행 수만 계산하며 복합 키·중복 제거·내부 페이지 때문에 전체 실측과 단순 비례하지 않는다. 전체 정의·수치는 [원시 JSON](evidence/a-physical-measurement.json), 재현 입력은 `ops/measurements/a-fixture.sql`에 있다.
