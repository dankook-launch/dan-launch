# D 물리 설계 측정

저장소 루트에서 Docker와 Python 3으로 실행한다.

```sh
python3 ops/measurements/d-physical.py
# 또는 비어 있는 결과 디렉터리를 지정한다.
python3 ops/measurements/d-physical.py --output /tmp/d-physical-new-run
```

운영 접속 문자열을 받지 않는다. 스크립트가 만든 일회용 `postgres:16` 컨테이너 안에만 새 DB 세 개를 만들고 종료 시 해당 컨테이너를 제거한다. 기존 컨테이너·DB·이미지는 삭제하지 않는다. 결과는 JSON 한 파일로 남는다. 재현에 사용한 migration/fixture 해시, 기준 커밋, PostgreSQL 버전과 planner 설정을 JSON에 기록한다. `postgres:16` 태그의 패치 버전은 실행 시 바뀔 수 있으므로 버전도 비교한다.

## 데이터와 검증 범위

- 기존 SQL migration을 순서대로 적용하고 FK·CHECK·UNIQUE·트리거를 유지한다. Flyway 실행 경로 자체를 시험하는 스크립트는 아니다.
- D 행 수는 공통 14.1의 초기 값 및 매년 같은 증가량으로 초기/1년/3년을 계산한다. 각각 1/2/4배다.
- 테이블별 초기 행 수: job 500, refund 3,500, settlement 130, settlement_item 10,400, delivery 20,000, email_log 21,000. 각 시나리오에서 이 수와 실측 행 수를 검증한다.
- project 200·pledge 16,000·pledge_benefit 28,000·benefit 800을 기준으로 관련 행도 함께 늘린다. 회원/팀은 공통 연간 증가를 따른다. payment는 후원 결제만 적재한다. **A/B/C 전체 공간을 측정하는 데이터셋이 아니다.**
- 200개 프로젝트 블록마다 성공 130·실패 60·진행 10. 환불은 대기 100·실패 100·완료 3,300, 정산은 지급 118·실패 6·대기 6. 상태 비율은 측정용 가정이다.
- delivery는 모두 EMAIL, 20,000건 중 첫 발송 실패 1,500·그중 1,000건 재발송 성공. email_log 21,000건, 최종 delivery FAILED 500건이다. 문자열은 고정 한국어 안내와 example.invalid 주소를 쓰며 바이트 길이는 JSON에 기록한다.
- 모든 SQL 적재는 물리 측정 전용이다. wallet·transfer 금융 흐름을 생성하지 않으므로 **IC 통과·업무 정합성·전체 시연 데이터라고 주장하지 않는다.** 기존 실제 금융 서비스 테스트와 근거를 분리한다.

## 측정 방식

VACUUM (ANALYZE) 후 기본 planner 설정으로 각 질의를 순차 5회 측정한다. 9개 질의는 현재 Java JDBC SQL에서 추출·실제 인자로 바인딩하며 추출이 모호하면 중단한다. 리워드 2개 질의는 미구현 설계용이라고 표시한다. 실제 코드의 서버 권한 검사·네트워크·트랜잭션 경합은 이 SQL 측정에 포함되지 않는다.

시간은 EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)의 Execution Time이다. 캐시를 비우지 않은 반복 실행이며 중간값·최소·최대·5개 원자료와 중간값 실행의 전체 계획을 저장한다. 한 번의 빠른 실행으로 TPS·SLA·1분 내 마감을 보장하지 않는다.

인덱스 비교는 격리 DB의 트랜잭션 안에서 비제약 인덱스 하나만 DROP하고 측정한 뒤 ROLLBACK한다. 인덱스 복원 후 다음 비교로 진행하며 실제 migration을 바꾸지 않는다. 인덱스 존재/부재 순서는 고정이라 캐시 순서 편향이 있을 수 있다. planner 강제 설정은 사용하지 않는다.

공간은 힙 `pg_relation_size`, 테이블/FSM/VM/TOAST `pg_table_size`, 인덱스 `pg_indexes_size`, 전체 `pg_total_relation_size`를 나누어 기록한다. **전체 = 테이블 + 인덱스**를 검증하며 전체 값에 인덱스를 또 더하지 않는다. D 여섯 테이블만 합산하고 시퀀스·WAL·DB 시스템 카탈로그·백업은 별도다.

행 모델은 `24B + 각 컬럼 평균 저장 바이트`를 8B 단위로 올림한 보정 모델이다. 평균 저장 바이트를 실측에서 얻으므로 독립적인 사전 예측값이 아니다. 컬럼 사이 정렬·NULL 비트맵·페이지별 분포 차이가 남는다. 원고는 이 모델과 실제 힙/총 크기를 구분한다.

현재 원고의 근거: `docs/physical-design/evidence/d-physical-measurement.json`. 실행 결과를 갱신하면 원고 숫자와 가정도 함께 검토한다.

## 관리자 목록 최적화 전후 비교

```sh
python3 ops/measurements/d-operations-list.py
```

`backend/src/test/resources/settle/operations-list-before.sql`의 고정 이전 SQL과 현재 Java JDBC SQL을 같은 일회용 DB에서 비교한다. 같은 fixture의 1/2/4배에서 47개 경계 페이지·빈 DB 결과를 대조하고, 첫/중간/마지막 20건 페이지·첫 100건 페이지의 실행계획을 측정한다. 전후 실행 순서를 번갈아 바꾸고 최초 1쌍 워밍업 후 각 5개 시간·중간값·대표 계획을 보존한다. 출력 경로/기존 파일 보존/격리 컨테이너 삭제 규칙은 위와 같다.

원래 `d-physical-measurement.json`은 PR #35 당시 질의의 역사적 근거로 보존한다. 현재 d-physical.py를 재실행하면 최적화된 목록 SQL이 추출된다. 전후 비교 결과는 별도 `d-operations-list-measurement.json`이며 이전 측정의 시간과 섞어 향상률을 계산하지 않는다. 금융 무결성/실제 운영 부하/전체 API 지연을 측정하는 실행기는 아니다.

## 2026-12-09 전체 공간·마감 지연 보완

`all-capacity.py`는 20테이블을 같은 조건으로 초기/1년/3년 규모 적재한다. `closing-latency.py`는 실제 60초 스케줄러의 1/50/120개 대상(마지막 조건은 70초 잠금)을 측정한다. 기존 D 실측은 보존한다. 실행·부작용·출력 경로는 [로컬 운영 실행서](../runtime/README.md), 가정과 해석은 [11장](../../docs/physical-design/11-local-operations.md)을 따른다.
