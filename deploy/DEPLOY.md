# optionhelper 배포

서버 공통 정보(접속, 방화벽, MySQL 구성)는 `~/.claude/agents/deploy-agent.md` 참고. 여기는 optionhelper 전용 내용만 둔다. 구성은 quantlog `deploy/`를 컨테이너 하나로 줄인 것이다.

## 구조
- 서버: `/opt/optionhelper` — `app.jar`, `Dockerfile`, `docker-compose.yml`, `remote-deploy.sh` (배포 때마다 올라감) + `.env`, `application-local.yml` (서버에만 있음)
- 컨테이너 **`optionhelper`**, 포트 **8082** (호스트 8082 → 컨테이너 8082, 로컬 실행도 8082). 주소 `http://<서버 IP>:8082`
  - 서버 포트 사용: 8080 quantlog, 8081 quantlog 게이트웨이(컴포즈 내부), 8085 pomodoro
- DB: 서버 호스트 MySQL의 `optionhelper` DB, 유저 `admin`. 컨테이너에서 `host.docker.internal:3306`. 테이블은 JPA `ddl-auto: update`로 생긴다
- 배포 방식 두 가지 모두 `deploy/deploy.sh`를 쓴다
  1. GitHub push(main) → `.github/workflows/deploy.yml` (ktlint·테스트·bootJar 후 배포)
  2. 로컬 수동: `DEPLOY_KEY=<키 경로> DEPLOY_HOST=<IP> deploy/deploy.sh`
- 서버 쪽은 `flock`으로 동시 배포를 막고, 기동 로그(`Started OptionHelperApplicationKt`)를 기다려 실패하면 이전 jar로 롤백한다. 처음 띄울 때 8082를 다른 프로세스가 쓰고 있으면 멈춘다.

## 서버에 한 번 만들어 두는 것 (저장소에 없음)
- DB: `sudo mysql -e "CREATE DATABASE IF NOT EXISTS optionhelper CHARACTER SET utf8mb4"`
- `/opt/optionhelper/.env` (권한 600) — `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`(`admin`), `SPRING_DATASOURCE_PASSWORD`
  - URL: `jdbc:mysql://host.docker.internal:3306/optionhelper?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8`
  - 환경변수가 `application-local.yml`의 로컬 DB 계정보다 우선한다
- `/opt/optionhelper/application-local.yml` (권한 600) — 로컬 파일(Claude·Alpha Vantage 키, 소스 선택)을 `deploy/sync-secrets.sh`로 복사

## 시크릿 동기화
로컬 `application-local.yml` 값을 바꿨으면 "서버 시크릿 동기화해줘" → `deploy/sync-secrets.sh` (복사 + 재시작 + 기동 확인). worktree에는 이 파일이 없으니 `LOCAL_SECRETS=<메인 체크아웃>/src/main/resources/application-local.yml`로 가리킨다.

## GitHub Secrets
`SSH_HOST`(서버 IP), `SSH_USER`(`ubuntu`), `SSH_KEY`(CI 전용 개인키 전체 내용)

## 주의
- 서버와 로컬은 DB가 따로라 모의투자 계좌·`daily_iv` 기록이 서로 다르다.
