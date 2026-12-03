#!/usr/bin/env bash
# 로컬 application-local.yml 을 서버로 복사하고 컨테이너를 재시작한다 (앱은 시작할 때만 설정을 읽는다).
# 로컬 파일은 읽기만 한다. worktree 에는 이 파일이 없으니 LOCAL_SECRETS 로 메인 체크아웃 파일을 가리킨다.
#   DEPLOY_KEY=<키 경로> DEPLOY_HOST=<IP> [LOCAL_SECRETS=<경로>] deploy/sync-secrets.sh
set -euo pipefail

: "${DEPLOY_HOST:?DEPLOY_HOST 필요}"
: "${DEPLOY_KEY:?DEPLOY_KEY 필요 (개인키 파일 경로)}"
DEPLOY_USER="${DEPLOY_USER:-ubuntu}"
REMOTE_DIR=/opt/optionhelper
SSH_OPTS=(-i "$DEPLOY_KEY" -o BatchMode=yes -o StrictHostKeyChecking=accept-new)

cd "$(dirname "$0")/.."
LOCAL_SECRETS="${LOCAL_SECRETS:-src/main/resources/application-local.yml}"
[ -f "$LOCAL_SECRETS" ] || { echo "$LOCAL_SECRETS 가 없다"; exit 1; }

ssh "${SSH_OPTS[@]}" "$DEPLOY_USER@$DEPLOY_HOST" "mkdir -p $REMOTE_DIR"
scp "${SSH_OPTS[@]}" "$LOCAL_SECRETS" "$DEPLOY_USER@$DEPLOY_HOST:$REMOTE_DIR/application-local.yml"
ssh "${SSH_OPTS[@]}" "$DEPLOY_USER@$DEPLOY_HOST" "chmod 600 $REMOTE_DIR/application-local.yml"

# 컨테이너가 아직 없으면(첫 배포 전) 복사만 하고 끝낸다. 배포와 같은 락을 쓴다.
ssh "${SSH_OPTS[@]}" "$DEPLOY_USER@$DEPLOY_HOST" \
  "flock -n $REMOTE_DIR/deploy.lock bash -c 'cd $REMOTE_DIR && \
  if ! docker ps --format \"{{.Names}}\" | grep -x optionhelper >/dev/null; then echo 복사 완료 \(컨테이너 없음, 첫 배포 때 적용\); exit 0; fi; \
  docker compose restart optionhelper && \
  for _ in \$(seq 1 40); do docker logs --since 1m optionhelper 2>&1 | grep -q \"Started OptionHelperApplicationKt\" && echo 재시작 성공 && exit 0; sleep 3; done; \
  echo 기동 확인 실패; docker logs --tail 30 optionhelper 2>&1; exit 1'"
