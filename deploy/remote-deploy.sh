#!/usr/bin/env bash
# 서버 쪽 배포 스크립트. deploy.sh 가 올려서 flock 아래에서 실행한다 (CI/로컬 동시 배포 방지).
# 새 jar 로 교체 → 컨테이너 재생성 → 기동 확인, 실패하면 이전 jar 로 롤백.
set -euo pipefail
cd /opt/optionhelper

PORT=8082
CONTAINER=optionhelper
MARKER="Started OptionHelperApplicationKt"

for f in .env application-local.yml; do
  [ -f "$f" ] || { echo "/opt/optionhelper/$f 가 없다 — deploy/DEPLOY.md 의 '서버에 한 번 만들어 두는 파일' 참고"; rm -f app.jar.new; exit 1; }
done

# 처음 띄울 때 다른 프로세스가 포트를 쓰고 있으면 멈춘다
if ! docker ps --format '{{.Names}}' | grep -x "$CONTAINER" >/dev/null \
  && ss -ltnH | awk '{print $4}' | grep -E ":$PORT\$" >/dev/null; then
  echo "포트 $PORT 를 이미 다른 프로세스가 쓰고 있다 — docker-compose.yml 의 포트를 바꿀 것"
  rm -f app.jar.new
  exit 1
fi

wait_started() {
  for _ in $(seq 1 40); do
    # grep -q 는 docker logs 를 SIGPIPE 로 죽여 pipefail 에 걸린다. 끝까지 읽도록 출력만 버린다.
    docker logs "$CONTAINER" 2>&1 | grep "$MARKER" >/dev/null && return 0
    sleep 3
  done
  return 1
}

[ -f app.jar ] && cp app.jar app.jar.prev
mv app.jar.new app.jar
docker compose up -d --build optionhelper
if wait_started; then
  echo "[optionhelper] 배포 성공 (포트 $PORT)"
  docker image prune -f >/dev/null
  exit 0
fi

echo "[optionhelper] 기동 확인 실패 — 마지막 로그:"
docker logs --tail 50 "$CONTAINER" 2>&1 || true
if [ -f app.jar.prev ]; then
  echo "[optionhelper] 이전 jar로 롤백"
  mv app.jar.prev app.jar
  docker compose up -d --build optionhelper
fi
exit 1
