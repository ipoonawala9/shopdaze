#!/usr/bin/env bash
# Runs the API in a container capped like Render Starter (512 MB, half a CPU), fires a burst of browsing at it,
# and reports peak memory. Fails if the container is OOM-killed or peaks over the budget.
#
#   bash scripts/memory-check.sh            build backend/Dockerfile (what Render runs)
#   bash scripts/memory-check.sh --local    use the jar from `mvn package` in eclipse-temurin:25-jre, same JVM flags
#
# Needs: Docker, the compose Postgres on localhost:5432 (docker compose up -d), curl.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NAME=daze-memory-check
PORT=18090
BUDGET_MB=${BUDGET_MB:-460}
REQUESTS=${REQUESTS:-3000}
SECRET="memory-check-secret-0123456789abcdef0123"
JAVA_OPTS="$(sed -n 's/^ENV JAVA_TOOL_OPTIONS="\(.*\)"$/\1/p' "$ROOT/backend/Dockerfile")"

cleanup() { docker rm -f "$NAME" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cleanup

run_args=(--name "$NAME" -d --memory=512m --memory-swap=512m --cpus=0.5 -p "$PORT:8080"
  -e DATABASE_URL=jdbc:postgresql://host.docker.internal:5432/daze
  -e DATABASE_USERNAME=daze -e DATABASE_PASSWORD=daze
  -e PROXY_SECRET="$SECRET" -e COOKIES_SECURE=false -e FRONTEND_URL=http://localhost:3000
  --add-host=host.docker.internal:host-gateway)

if [[ "${1:-}" == "--local" ]]; then
  (cd "$ROOT/backend" && mvn -q -DskipTests package)
  JAR="$(ls "$ROOT"/backend/target/daze-api-*.jar | grep -v original | head -1)"
  docker run "${run_args[@]}" -e JAVA_TOOL_OPTIONS="$JAVA_OPTS" -v "$JAR:/app/app.jar:ro" \
    eclipse-temurin:25-jre java -jar /app/app.jar >/dev/null
else
  docker build -q -t daze-api:check "$ROOT/backend" >/dev/null
  docker run "${run_args[@]}" daze-api:check >/dev/null
fi

echo "waiting for the API…"
for _ in $(seq 1 90); do
  curl -sf "http://localhost:$PORT/api/health" >/dev/null && break
  sleep 2
done
curl -sf "http://localhost:$PORT/api/health" >/dev/null || { docker logs --tail 40 "$NAME"; echo "API didn't start"; exit 1; }

PEAK_FILE="$(mktemp)"
echo 0 > "$PEAK_FILE"
sample() {
  while docker inspect "$NAME" >/dev/null 2>&1; do
    used="$(docker stats --no-stream --format '{{.MemUsage}}' "$NAME" 2>/dev/null | awk '{print $1}')"
    mb="$(echo "$used" | awk '/GiB/{printf "%d", $1*1024; next} /MiB/{printf "%d", $1; next} /KiB/{printf "%d", $1/1024}')"
    [[ -n "$mb" && "$mb" -gt "$(cat "$PEAK_FILE")" ]] && echo "$mb" > "$PEAK_FILE"
    sleep 2
  done
}
sample &
SAMPLER=$!

SLUGS=$(curl -s -H "X-Daze-Proxy-Secret: $SECRET" "http://localhost:$PORT/api/products?sort=featured" \
  | grep -o '"slug":"[a-z0-9-]*"' | cut -d'"' -f4 | sort -u | tr '\n' ' ')
[[ -n "$SLUGS" ]] || { echo "no products came back"; exit 1; }
read -r -a SLUG_LIST <<< "$SLUGS"

echo "firing $REQUESTS requests, 20 at a time…"
START=$(date +%s)
for i in $(seq 1 "$REQUESTS"); do
  slug=${SLUG_LIST[$((i % ${#SLUG_LIST[@]}))]}
  case $((i % 5)) in
    0) path="/api/products?sort=featured" ;;
    1) path="/api/products/$slug" ;;
    2) path="/api/products/$slug/recommendations" ;;
    3) path="/api/recommendations/for-you?recent=$slug" ;;
    4) path="/api/search/suggest?q=${slug:0:3}" ;;
  esac
  # a different client address per request, so the per-address limits don't turn this into a 429 test
  echo "$path 10.$((i / 65536 % 256)).$((i / 256 % 256)).$((i % 256))"
done | xargs -P 20 -n 2 sh -c 'curl -s -o /dev/null -w "%{http_code}\n" -H "X-Daze-Proxy-Secret: '"$SECRET"'" -H "X-Daze-Client-IP: $1" "http://localhost:'"$PORT"'$0"' \
  | sort | uniq -c | sed 's/^/  status /'
echo "took $(( $(date +%s) - START )) s"

sleep 4
kill "$SAMPLER" 2>/dev/null || true
wait "$SAMPLER" 2>/dev/null || true
# what the memory is: the JVM's own (anon) versus file cache the kernel can drop under pressure
docker exec "$NAME" sh -c 'awk "/^(anon|file) /{printf \"  %s %d MB\n\", \$1, \$2/1048576}" /sys/fs/cgroup/memory.stat' 2>/dev/null || true
docker exec "$NAME" sh -c 'grep VmRSS /proc/1/status' 2>/dev/null | sed 's/^/  java /' || true
OOM="$(docker inspect -f '{{.State.OOMKilled}}' "$NAME" 2>/dev/null || echo true)"
RUNNING="$(docker inspect -f '{{.State.Running}}' "$NAME" 2>/dev/null || echo false)"
PEAK="$(cat "$PEAK_FILE")"
echo "peak memory: ${PEAK} MB (budget ${BUDGET_MB} MB of 512); still running: $RUNNING; OOM-killed: $OOM"
[[ "$OOM" == "false" && "$RUNNING" == "true" && "$PEAK" -le "$BUDGET_MB" ]]
