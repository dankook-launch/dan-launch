# 단일 서버 배포·검증

## 실행

Docker와 Compose가 있는 환경에서 저장소 루트에서 실행한다. DB는 외부 포트를 열지 않고 app 컨테이너에서만 접근한다.

```sh
export DB_PASSWORD='<검증용 DB 암호>'
export ADMIN_PASSWORD='<검증용 관리자 암호>'
export APP_PORT=8080
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml ps
```

PowerShell:

```powershell
$env:DB_PASSWORD='<검증용 DB 암호>'
$env:ADMIN_PASSWORD='<검증용 관리자 암호>'
$env:APP_PORT='8080'
docker compose -f docker-compose.prod.yml up -d --build
```

`http://localhost:8080`에서 SPA와 `/api/**`를 같은 출처로 제공한다. Docker 빌드는 Node 22에서 프론트를 만들고 Java 21에서 bootJar를 만든 후 JRE 이미지에서 UID 10001로 실행한다. DB healthcheck 후 앱을 시작한다. 로컬 산출물만 만들 때는 Java 21/Node 22 환경에서 `sh scripts/build.sh`를 실행한다.

## 리허설

2026-12-04 별도 Compose 프로젝트 `dan-launch-c-prod`, 포트 18081에서 깨끗한 DB 볼륨으로 이미지 빌드와 app/db 기동을 수행했다. 개발 DB나 다른 프로젝트의 5432 포트는 변경하지 않았다.

- 단일 서버 로그인·쿠키/CSRF·충전·동일 키 재전송·거래 내역·관리자 수입 E2E: wallet.spec.ts, revenue.spec.ts.
- 위 두 E2E는 운영 Compose 단일 서버(18081)에서 실제로 통과했다(2 passed). 프론트 정적 파일이 jar에 포함되어 직접 로그인 경로 접속·새로고침도 성공했다.
- 전체 17단계 시연은 `c-e2e-status.md`의 선행 기능 누락으로 미완료다.
- 테스트 결과·기동 로그를 확인한 뒤 이 문서에 실제 결과를 기록한다. DB 비밀번호와 세션 값은 결과 문서에 기록하지 않는다.

## 중지·재기동

```sh
docker compose -f docker-compose.prod.yml stop
docker compose -f docker-compose.prod.yml start
```

이미 생성된 DB 볼륨의 사용자 비밀번호와 관리자 비밀번호는 환경변수를 바꾸는 것만으로 갱신되지 않는다. 재배포 전에 기존 DB 사용자·관리자 계정의 설정을 확인한다. 볼륨을 삭제하는 명령은 재배포 절차에 포함하지 않는다.
