# 11. 로컬 운영 검증·전체 공간 보완

2026-12-09, 기능 기준 main b0acaae. 사용자가 지정한 별도 Docker 환경에서 운영 계정·스케줄 백업·복구 전환·반복 모니터링·마감 지연을 검증했다. 기존 시연 DB와 원래 작업 브랜치는 보존했다. 실행 방법은 [운영 실행서](../../ops/runtime/README.md), 요구사항별 인계는 [D 최종 인계](../development/d-final-handoff.md)다.

## 11.1 구성과 권한 수정

Docker 프로젝트 dan-launch-d-ops의 db/app/jobs와 독립 볼륨을 사용한다. 앱은 127.0.0.1:18081에만 공개한다. 초기 demo seed만 관리자 계정으로 실행한 뒤, 앱 launch_app / 마이그레이션 launch_owner / 백업 launch_backup / 모니터링 launch_monitor를 분리했다.

실행 중 공통 권한 스크립트에서 두 누락을 발견했다. V401의 reward_batch가 INSERT 허용 목록에 없어 Q3 기록을 만들 수 없었다. 또 PostgreSQL 행 잠금은 대상 테이블의 한 컬럼 이상 UPDATE 권한이 필요한데 team이 조회 전용이라 실제 대표 조회·정산 잠금이 실패했다. reward_batch SELECT/INSERT와 team의 UPDATE(team_id)만 추가했다. team 전체 UPDATE와 이름 변경, reward_batch UPDATE/DELETE는 계속 거부한다. 기존 포트와 DB 구조는 변경하지 않았다.

현재 앱 연결이 관리자 아닌 launch_app임을 확인했다. 제한 역할로 실제 팀 행 잠금·Q3 신규 저장/동일 키 재요청을 실행했고, reward_batch UPDATE 거부를 실제 SQL로 확인했다. 모니터링 계정은 member SELECT가 없고 백업 계정은 wallet UPDATE가 없다. jobs에는 운영 코드와 백업·감시용 pgpass만 연결하며 앱/관리자 비밀 파일이 있는 저장소 루트는 연결하지 않는다.

## 11.2 백업·복원·전환 결과

| 항목 | 결과 |
|---|---|
| 매일 00:00 Asia/Seoul | cron 설치, 실제 cron 데몬의 임시 1분 probe로 백업 성공 확인 후 probe 제거 |
| 지속 감시 | 매분 실행, 60초 간격의 실제 2표본 확인; 실패 환불 경보 감지 |
| 복원 | 새 DB launch_restore_75e75a37 생성, 기존 restore.sh와 IC-1~4 모두 0 |
| 권한 재적용 | owner/app/backup/monitor 역할 적용, 지갑·환불·request_key·reward_batch 스냅샷 일치 |
| 앱 전환 | 복구 DB 연결 후 동일 Q3 요청 결과 assigned=3/skipped=0/leftoverCodes=3 유지 |
| 신규 쓰기 | 복구된 앱에서 실제 1,000원 충전 201, 이후 IC-1~4 0 |
| 원본 보존 | 전환 후 금융 쓰기가 source launch의 스냅샷을 바꾸지 않음 |
| 전환 이후 | 복구 DB 백업·모니터링 성공, 서비스 계속 실행 |

총 19개 체크가 통과했다. 마지막 실행에서는 앱을 멈춘 뒤 launch_backup 계정으로 생성한 dump 자체를 복원했다. 복구+IC 명령은 소규모 로컬 dump에서 0.241초였으며 앱 재기동/준비까지 포함한 장애 복구 시간은 아니다. 전체 수치·체크는 [운영 JSON](evidence/d-local-operations.json), 파일 연결 범위를 좁힌 후 재검증은 [후속 JSON](evidence/d-local-operations-hardening.json)에 남겼다.

실패 기록을 성공으로 바꾸지 않았다. 관리자 계정의 안정된 dump를 사용했던 중간 성공 기록도 d-local-operations-initial-pass.json에 별도 보존하고, 최종 근거는 제한 백업 계정의 dump로 대체했다. 첫 감시 SQL의 괄호 누락으로 실패한 실행은 [별도 기록](evidence/d-local-operations-initial-failed.json)에 보존했다. 제한 계정 정산의 team 권한 오류를 수정하고 해당 FAILED 건을 관리자 재실행해 PAID로 복구한 뒤, 최종 전체 검증을 다시 실행했다. demo의 의도된 FAILED 환불 1건은 고장 시연 데이터이며 감시 JSON에서 refund_failed 경보로 관측됐다.

백업은 기존 backup.sh의 임시 파일 검증·원자적 공개·14일 보관을 사용한다. 감시는 미처리/실패 환불·정산, 종료 후 ONGOING 프로젝트 수/최대 지연, 잠금 대기, pg_stat_statements 호출/총 실행 시간, **현재 DB**의 마지막 성공 백업 나이를 기록한다. SQL 본문·개인정보는 내보내지 않는다. 실패/잠금·마감 120초 초과·백업 25시간 초과를 JSON alerts로 표시하며 외부 메시지는 발송하지 않는다. 감시 JSONL은 UTC 날짜별 14일 보존한다.

## 11.3 실제 마감 스케줄러 지연

앱 코드는 main과 같고 fixedDelay=60,000ms, 1회 후보 최대 50개다. 별도 DB/앱 3쌍을 같은 호스트에서 동시에 실행했다. 후원 0건인 합성 프로젝트의 종료 시각부터 판정 시각까지 측정했으며 일반 API 트래픽은 넣지 않았다.

| 대상 수 | 잠금 조건 | 최소 지연(초) | 중앙값(초) | 최대 지연(초) |
|---|---|---|---|---|
| 1 | 없음 | 57.764 | 57.764 | 57.764 |
| 50 | 없음 | 57.762 | 57.800 | 57.825 |
| 120 | 프로젝트 1의 FOR SHARE 70초 | 62.289 | 122.408 | 182.500 |

120개에서는 실제 잠금 대기를 관측했고 lock_timeout 실패 후 후속 주기에서 재시도했다. 모든 프로젝트가 목표 미달 FAILED로 판정되고 IC-1~4는 0행이었다. fixedDelay는 처리 완료 이후 다음 대기이고 한 번에 50개까지 처리하므로 1분 상한을 보장하지 않는다. 이번 측정은 부하 조건별 예시이며 반복 실험의 백분위나 운영 SLA가 아니다.

[프로젝트별 지연·작업 상태·버전](evidence/d-closing-latency.json). 최초 fixture의 필수 video_url 누락은 [실패 기록](evidence/d-closing-latency-initial-failed.json)에 보존하고 수정 후 세 조건 모두 다시 실행했다.

## 11.4 동일 조건 전체 공간

20개 업무 테이블을 같은 PostgreSQL 16/마이그레이션/fixture 정책으로 각각 새 DB에 적재했다. 초기 43,859,968B(41.828MiB), 1년 85,098,496B(81.156MiB), 3년 167,477,248B(159.719MiB)다. 테이블별 행 수, table+index=total 및 테이블 집합을 검사했다.

1년·3년은 초기+연간 증가×연수라는 가정으로 지금 적재한 합성 규모다. 실제 성장 관측이 아니다. 전체 VACUUM FULL 후 크기로, WAL/백업/파일시스템/운영 MVCC 팽창을 제외한다. 금융 원장 정합성을 재현한 fixture도 아니다. 과거 담당별 다른 fixture를 합친 45.953MiB와 비교해 절감 효과를 주장하지 않는다. 초기 실측 보정 모델의 장기 예상치 82.078/162.555MiB와도 구분한다. 상세 가정·20개 테이블 표·원시 값은 [4.4 통합 합계](04-4-total.md)와 [공간 JSON](evidence/all-capacity.json)에 있다.

## 11.5 완료 범위

로컬 환경의 설치·단기 실제 실행·복원 앱 전환을 완료했다. 자정 시각 경과와 14일 연속 보관을 기다려 관찰한 것은 아니며, Docker Desktop 종료·호스트 절전 중에는 스케줄이 실행되지 않는다. 호스트 재부팅 복구·장기 SLA·외부 운영 서버는 이번 결과에 포함하지 않는다. 기존 main의 backend 173개/frontend 9개/연속 시연 242.3초는 이전 실행 기록이며 이번 새로운 실행 수치와 합산하지 않는다.
