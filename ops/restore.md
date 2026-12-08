# PostgreSQL 백업·복구 절차

D.7 / 요구사항 5.5. PostgreSQL 16 기준. 운영 설정 예시이며 저장소 변경으로 cron을 설치하거나 서비스 DB를 전환하지 않는다.

## 1. 실행 환경과 백업

PostgreSQL 16의 `pg_dump`, `pg_restore`, `psql`, `createdb`, Bash, awk, find가 필요하다. 저장소 전체를 두어 `check-integrity.sh`가 앱의 `backend/src/main/resources/settle/integrity.sql`을 읽을 수 있어야 한다. 백업 경로는 하드 링크를 지원하는 로컬 파일시스템을 사용한다.

환경 변수는 다음과 같다. 호스트·포트·사용자는 `PGHOST`·`PGPORT`·`PGUSER`도 대체값으로 지원한다. DB 이름은 `DB_NAME`으로 지정한다.

```sh
export DB_HOST=localhost DB_PORT=5432 DB_USER=launch DB_NAME=launch
export BACKUP_DIR=/var/backups/dan-launch
export PGPASSFILE=/etc/dan-launch/backup.pgpass
bash ops/backup.sh
```

비밀번호는 권한 0600의 libpq password 파일로 제공한다. 내용은 `host:port:database:user:password` 형식이며 복구용 새 DB와 `postgres` 관리 DB에 접속할 때도 맞는 항목이 있어야 한다. 테스트에서는 `PGPASSWORD`도 지원한다. 스크립트는 비밀번호를 인자나 로그에 출력하지 않는다. 백업 계정은 전체 대상 객체를 읽을 수 있어야 하며 복구 계정은 DB 생성과 객체 복원이 가능해야 한다. 읽기·DDL 권한이 제한된 `launch_app`을 복구 계정으로 사용하지 않는다.

출력은 완성된 아카이브의 절대 경로다. 파일 이름은 `launch_UTC시각_무작위6자리.dump`, 형식은 PostgreSQL custom, 파일 권한은 0600이다. 임시 파일에 dump한 후 목차를 검사하고 하드 링크로 원자적으로 공개한다. 이름 충돌 시 기존 파일을 덮어쓰지 않는다. 실패한 임시 파일은 제거하며 이전 백업은 남긴다.

새 백업 성공 후에만 같은 명명 규칙의 완성 파일 중 수정 시각이 **14×24시간 이상** 지난 파일을 삭제한다(`find -mtime +13`). 다른 이름·하위 디렉터리·미완성 파일은 대상이 아니다. 같은 디렉터리를 다른 DB 백업과 공유하지 않는다. 목차 검사는 전체 데이터 복원 성공을 보장하지 않으므로 아래 복구 리허설을 함께 수행한다.

## 2. 매일 00:00 실행

운영 호스트의 시간대가 `Asia/Seoul`인지 확인한다. 파일명은 UTC지만 cron 실행 시각은 호스트 시간대를 따른다. 아래는 `/opt/dan-launch` 배치와 보호된 `/etc/dan-launch/backup.env` 환경 파일을 사용하는 **사용자 crontab 예시**다. PATH에는 PostgreSQL 16 실행 파일 경로를 포함한다.

```cron
PATH=/usr/local/bin:/usr/bin:/bin
0 0 * * * /bin/bash -c 'set -a; . /etc/dan-launch/backup.env; set +a; exec /opt/dan-launch/ops/backup.sh' >> /var/log/dan-launch-backup.log 2>&1
```

`backup.env`에는 1절의 변수와 PGPASSFILE 경로를 지정한다. 실행 계정이 백업·로그 디렉터리에 쓸 수 있도록 미리 준비한다. 일일 성공 로그·파일 생성 시각·크기와 실패 종료를 확인한다. 14일 보관은 로컬 아카이브 보관 정책이며 다른 호스트 복제나 PITR은 이번 구현 범위에 포함되지 않는다.

DB 포트를 호스트에 공개하지 않는 Docker 배포에서는 PostgreSQL 16 클라이언트 컨테이너를 DB와 같은 네트워크에 연결하고, 저장소(읽기 전용)·백업 디렉터리·password 파일을 마운트하여 같은 스크립트를 실행한다. `DB_HOST`는 해당 네트워크의 DB 서비스 이름으로 설정한다. 현재 Compose의 네트워크·서비스 이름을 확인하여 설정하며 배포 파일을 변경할 필요는 없다.

## 3. 새 DB로 복구하고 정합성 확인

```sh
# DB_NAME은 원본 이름이며 두 번째 인자는 아직 존재하지 않는 복구 DB 이름이다.
bash ops/restore.sh /var/backups/dan-launch/launch_YYYYMMDDTHHMMSSZ_XXXXXX.dump launch_restore
DB_NAME=launch_restore bash ops/check-integrity.sh
```

`restore.sh`는 아카이브 목차 검사 → template0 기반 새 DB 생성 → 단일 트랜잭션 복원 → IC-1~4 검사 순서로 실행한다. 기존 DB·원본 DB·예약 DB는 덮어쓰지 않는다. 복원 실패 시 새 DB는 조사용으로 남고, 앱 연결은 바뀌지 않는다. IC 위반도 종료 코드 0으로 처리하지 않는다. 조사 후 다시 시도할 때는 다른 새 DB 이름을 사용한다.

IC 검사는 앱과 같은 SQL 네 개를 하나의 읽기 전용 REPEATABLE READ 트랜잭션에서 실행한다. 각 출력 `IC-n|0`은 해당 검사의 위반 0행을 의미한다. 위반 또는 SQL/접속 오류는 비정상 종료다. 앱의 업무 트랜잭션 격리 수준을 바꾸는 설정은 아니다.

복원은 이식 가능한 격리 검증을 위해 `--no-owner --no-privileges`를 사용하므로 객체 소유자는 복구 계정이다. `pg_dump`는 클러스터 역할·비밀번호 등의 전역 설정을 포함하지 않는다. **운영 전환 전에는** C의 `ops/db-roles.sql`과 `ops/verify-db-roles.sql` 절차로 소유권·권한을 적용·검증하고 실제 앱/Flyway 계정으로 접속을 확인해야 한다. 이 리허설은 그 운영 역할 전환까지 검증한 결과가 아니다.

## 4. 복구 DB에서 미처리 작업 재개

1. 동일 버전 앱을 별도 포트에서 띄우고 datasource URL의 DB 이름을 복구 DB로 명시한다. 검증 중에는 `--app.scheduler.enabled=false`로 자동 처리를 멈춘다. 원본 앱·DB를 변경하지 않는다.
2. 관리자 로그인 후 `/admin/operations`에서 환불 PENDING/FAILED, 정산 PENDING/FAILED를 확인한다. 이미 DONE/PAID인 건은 재지급하지 않는다.
3. 환불은 개별 `POST /api/admin/refunds/{refundId}/retry` 또는 프로젝트별 `POST /api/admin/operations/projects/{projectId}/refunds/retry`로 재실행한다. 실제 요청은 세션·CSRF를 사용한다. 프로젝트별 재실행은 건별 트랜잭션이며 실패만 다시 조사한다.
4. 정산은 `POST /api/admin/settlements/{settlementId}/retry`로 재실행한다. 현재 main의 실제 A TeamAuthorization으로 지급 시점의 대표를 결정한다. 이미 PAID인 정산은 409로 거부되며 추가 원장 이동이 없어야 한다. 과거 A 부재 환경의 BUSY 503 기록은 현재 리허설의 성공 조건이 아니다.
5. 처리 후 IC-1~4, 환불/정산 상태, 보관 잔액, 원장 중복 여부를 다시 확인한다. 원본 DB가 바뀌지 않았는지도 확인한다.
6. 검증 종료 후 복구 앱을 종료한다. 운영 전환·스케줄러 재개는 검증된 연결 대상과 역할 설정을 갖춘 별도 배포 절차로 진행한다.

## 5. 재현 가능한 격리 리허설

Java 21, Docker, Python 3가 필요하다. 저장소 루트에서 실행한다.

```sh
(cd backend && ./gradlew bootJar)
python3 ops/tests/backup-restore-rehearsal.py
```

리허설은 PostgreSQL 16 일회용 컨테이너, Linux 백업 볼륨, 임시 디렉터리, 별도 앱 프로세스를 생성한다. 백업 볼륨을 사용해 Docker Desktop에서도 0600 권한과 하드 링크를 Linux 파일시스템에서 검사한다. 종료 시 아카이브를 출력된 임시 경로로 복사하고 자신이 만든 컨테이너·볼륨·앱을 정리한다. 로그·dump·`result.json`은 해당 경로에 남는다. 고정 운영 포트·DB를 사용하지 않는다. `assert` 검증을 수행하므로 Python의 `-O` 옵션은 사용하지 않는다.

팀·회원 가입·팀원 추가와 복구 후 대표 위임은 실제 A API를 사용한다. 프로젝트·프로젝트 지갑 및 특정 판정/중단 상태는 **테스트 전용 SQL**로 준비하므로 심사·자동 시작·마감까지 포함한 전체 시연은 아니다. 충전·후원·환불·정산·복원 후 충전은 실제 B/C/D API로 처리한다. 복구한 팀의 대표를 A API로 변경한 뒤 새 대표에게 940원, 플랫폼에 60원이 한 번만 지급되고 재시도는 409인 것을 확인한다. 원본의 대표·대기 정산·회원 잔액·환불 상태는 유지되어야 한다. 별도 복제 DB에서만 잔액 불일치를 주입하여 IC 실패 종료도 확인한다.

실행 결과·측정 범위는 [운영 보고서](../docs/physical-design/08-operations.md), 현재 A 연동 결과는 [복구 정산 검증 근거](../docs/physical-design/evidence/a-restored-settlement-verification.json)를 참고한다. [기존 D 검증 근거](../docs/physical-design/evidence/d-backup-restore-verification.json)는 당시 A 부재 환경의 기록으로 보존한다.
