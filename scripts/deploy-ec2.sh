#!/usr/bin/env bash
set -euo pipefail
umask 077

commit=${1:?Missing commit SHA}
registry=${2:?Missing GHCR image prefix}
compose_payload=${3:?Missing Compose configuration}
[[ "$commit" =~ ^[0-9a-f]{40}$ ]]
[[ "$registry" =~ ^ghcr\.io/[a-z0-9._-]+/[a-z0-9._-]+$ ]]

project=/home/ubuntu/warehouse
releases=/var/lib/warehouse-deploy
release="$releases/$commit"
active="$releases/current"
install -d -m 700 "$releases" "$release"
exec 9>"$releases/lock"
flock -w 30 9
[[ -s "$project/.env" && -s "$project/docker-compose.yml" ]]

compose=(docker compose --project-name warehouse --project-directory "$project" --env-file "$project/.env")
previous=(-f "$project/docker-compose.yml")
if [[ -L "$active" ]]; then
    previous_dir=$(readlink -f "$active")
    previous=(-f "$previous_dir/compose.yml" -f "$previous_dir/images.yml")
fi

printf '%s' "$compose_payload" | base64 -d > "$release/compose.yml"
cat > "$release/images.yml" <<YAML
services:
  postgres:
    image: ${registry}-postgres:${commit}
  backend:
    image: ${registry}-backend:${commit}
  frontend:
    image: ${registry}-frontend:${commit}
YAML

candidate=(-f "$release/compose.yml" -f "$release/images.yml")
"${compose[@]}" "${candidate[@]}" config --quiet
"${compose[@]}" "${candidate[@]}" pull

smoke_test() {
    local status
    for attempt in {1..10}; do
        if curl --fail --silent --show-error --max-time 5 http://127.0.0.1:5173/healthz >/dev/null &&
           status=$(curl --silent --show-error --max-time 5 --output /dev/null --write-out '%{http_code}' http://127.0.0.1:5173/api/auth/me) &&
           [[ "$status" == 401 ]]; then
            return 0
        fi
        sleep 2
    done
    return 1
}

if "${compose[@]}" "${candidate[@]}" up -d --no-build --pull never --wait --wait-timeout 180 &&
   smoke_test; then
    ln -sfn "$release" "$releases/current.new"
    mv -Tf "$releases/current.new" "$active"
    "${compose[@]}" "${candidate[@]}" ps
    exit 0
fi

echo 'Deployment failed. Restoring the previous Compose release.' >&2
"${compose[@]}" "${previous[@]}" up -d --no-build --pull never --wait --wait-timeout 180
exit 1
