# D 로컬 운영 실행서

전용 Docker 프로젝트 `dan-launch-d-ops`와 `127.0.0.1:18081`을 사용한다. Docker Desktop이 실행 중이어야 한다. 원래 시연(18080)과 DB 볼륨을 공유하지 않는다. 원격 DB 접속 인자를 받지 않는다.

## 시작·중지

저장소 루트에서:

```bash
python3 ops/runtime/manage.py up
python3 ops/runtime/manage.py status
python3 ops/runtime/manage.py stop
```

최초 up은 이미지를 빌드하고 관리자 계정으로 새 DB와 demo 데이터를 만든 다음 앱을 제한 계정으로 재시작한다. 이후 up은 저장된 DB/현재 복구 대상 연결을 보존한다. 중지는 볼륨을 삭제하지 않는다. 기존 볼륨이 있는데 초기화 표식이 없으면 자동 초기화를 거부하므로 로그·데이터를 먼저 확인한다. 동명 스택은 한 번에 하나만 사용한다.

현재 인계 상태는 복구 DB `launch_restore_75e75a37`에 연결되어 있다. 원본 `launch`은 보존했다. 로그인은 demo의 `s1@dankook.ac.kr / demo1234!`, 관리자는 `admin@dankook.ac.kr / admin1234!`다. 로컬 전용 시연 계정이며 외부에 노출하지 않는다.

비밀은 `.d-ops.local/`의 0600 파일, 디렉터리 0700에 생성하고 Git/이미지 빌드 대상에서 제외한다. db/owner/app/backup/monitor 자격증명은 각각 다르다. jobs는 backup/monitor pgpass만 연결한다. 로그나 PR에 compose.env/secrets.json 내용을 복사하지 않는다.

## 백업·모니터링 확인

```bash
docker exec dan-launch-d-ops-jobs-1 cat /metrics/backup-latest.json
docker exec dan-launch-d-ops-jobs-1 cat /metrics/monitor-latest.json
docker exec dan-launch-d-ops-jobs-1 cat /etc/cron.d/dan-launch
docker exec dan-launch-d-ops-jobs-1 python3 /workspace/ops/runtime/job.py backup
docker exec dan-launch-d-ops-jobs-1 python3 /workspace/ops/runtime/job.py monitor
```

매일 00:00 KST 백업, 매분 감시, 파일별 flock으로 중복 실행 방지. 백업은 archives 볼륨, JSON 상태/날짜별 이력은 metrics 볼륨에 저장한다. JSONL 14일 보존이며 cron.log/probe.log는 진단용으로 장기 운영 시 별도 회전이 필요하다. 백업 script 자체의 14일 보관은 기존 구현을 따른다. Docker/호스트가 꺼져 있는 동안 누락된 cron 실행을 자동 보충하지 않으므로 다시 켠 뒤 마지막 백업 나이를 확인하고 필요하면 위 수동 백업을 실행한다.

alerts는 JSON에서 확인한다. 기본 demo의 FAILED 환불 1건은 고장 주입 시연용이므로 refund_failed 경보가 예상된다. 다른 실패는 관리자 운영 화면에서 원인을 확인하고 재실행한다. 원장/지갑 상태를 직접 고쳐 경보만 지우지 않는다. 외부 알림 전송은 구성하지 않았다.

## 재현과 복구

`verify.py`는 **검증용 전용 스택**의 앱/작업을 잠시 중단하고, 리워드 지급·새 DB 복원·연결 전환·1,000원 충전을 실제로 수행한다. 검증 결과는 복구 DB를 활성 상태로 남긴다. 일반 읽기 전용 점검이 아니다.

최초 검증용 새 checkout/스택에서 `python3 ops/runtime/verify.py`로 실행한다. 이미 있는 증거 JSON은 덮어쓰지 않는다. 재검증은 `--output /tmp/new-operations.json`으로 새로운 경로를 지정하고 이전 증거를 보존한다. 미지급 demo 혜택 그룹이 필요하므로 반복 실행으로 소진하면 기존 볼륨을 지우지 말고 별도의 검증 환경을 준비한다. 현재 제출 근거를 다시 만들려고 이 명령을 실행할 필요는 없다.

복구 절차는 앱·jobs 중지 → 안정된 원본 백업 → restore.sh로 새 이름의 DB 생성 → IC 0 확인 → db-roles.sql/runtime roles.sql 재적용 → compose.env의 APP_DB를 새 대상에 맞춤 → 앱·jobs 시작 → Q3 재요청/신규 쓰기/IC/원본 보존 확인 순서다. verify.py가 이 순서를 구현한다. restore.sh 자체는 기존 DB를 삭제하거나 앱을 자동 전환하지 않는다. 실패 시 생성된 DB를 보존하고 원인부터 확인한다. 계정 재적용의 비밀 전달은 manage.roles를 사용하며 비밀번호를 명령 인자에 넣지 않는다.

## 별도 합성 실험

```bash
python3 ops/measurements/all-capacity.py --output /tmp/d-new-capacity
python3 ops/measurements/closing-latency.py --output /tmp/d-new-latency.json
```

새 출력 경로를 사용한다. 공간 스크립트는 독립 컨테이너, 지연 스크립트는 독립 DB/앱/네트워크를 만들고 자신의 자원만 정리한다. 지연 실험은 up에서 빌드한 `dan-launch-d-ops-app` 이미지를 사용한다. 기존 운영/시연 DB는 대상이 아니다. 결과의 합성 조건과 한계는 [물리 설계 11장](../../docs/physical-design/11-local-operations.md)을 따른다.
