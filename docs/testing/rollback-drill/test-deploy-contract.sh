#!/usr/bin/env bash
# Executed INSIDE a disposable Debian container without host Docker access.
set -euo pipefail
export LC_ALL=C
source_script=/exercise/deploy-ec2.sh
[[ -f "$source_script" && -f /.dockerenv ]]
[[ ! -e /var/run/docker.sock ]]
[[ ! -e /home/ubuntu/warehouse && ! -e /var/lib/warehouse-deploy ]]
command -v flock >/dev/null
command -v bash >/dev/null

mkdir -p /home/ubuntu/warehouse /var/lib/warehouse-deploy /tmp/mock
printf 'DRILL_ONLY=true\n' > /home/ubuntu/warehouse/.env
printf 'services: {}\n' > /home/ubuntu/warehouse/docker-compose.yml
export PATH="/tmp/mock:$PATH"
export TRACE=/tmp/deploy-trace
export OLD_SHA=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
export NEW_SHA=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
export MODE=success

cat > /tmp/mock/docker <<'MOCK'
#!/usr/bin/env bash
set -eu
printf 'docker %s\n' "$*" >> "$TRACE"
if [[ " $* " == *' up '* && "$*" == *"/$NEW_SHA/"* && "$MODE" == startup ]]; then
    exit 42
fi
exit 0
MOCK
cat > /tmp/mock/curl <<'MOCK'
#!/usr/bin/env bash
set -eu
printf 'curl %s\n' "$*" >> "$TRACE"
if [[ "$*" == *'/api/auth/me'* ]]; then
    if [[ "$MODE" == smoke ]]; then printf 503; else printf 401; fi
fi
exit 0
MOCK
printf '#!/usr/bin/env bash\nexit 0\n' > /tmp/mock/sleep
chmod +x /tmp/mock/{docker,curl,sleep}

root=/var/lib/warehouse-deploy
registry=ghcr.io/drill/warehouse
payload=$(printf 'services: {}\n' | base64 -w0)

for MODE in success startup smoke; do
    export MODE
    # Fresh in-container fixture; never a host path or real Docker operation.
    rm -rf "$root/$OLD_SHA" "$root/$NEW_SHA" "$root/current" "$root/current.new"
    mkdir -p "$root/$OLD_SHA"
    printf 'services: {}\n' > "$root/$OLD_SHA/compose.yml"
    printf 'services: {}\n' > "$root/$OLD_SHA/images.yml"
    ln -s "$root/$OLD_SHA" "$root/current"
    : > "$TRACE"
    set +e
    bash "$source_script" "$NEW_SHA" "$registry" "$payload" > /tmp/case-output 2>&1
    rc=$?
    set -e
    cat /tmp/case-output
    cat "$TRACE"
    grep -F "$root/$NEW_SHA/compose.yml" "$TRACE" | grep -q ' up '
    if [[ "$MODE" == success ]]; then
        [[ "$rc" == 0 && $(readlink -f "$root/current") == "$root/$NEW_SHA" ]]
        if grep -F "$root/$OLD_SHA/compose.yml" "$TRACE" | grep -q ' up '; then exit 1; fi
        grep -q '/api/auth/me' "$TRACE"
    else
        [[ "$rc" == 1 && $(readlink -f "$root/current") == "$root/$OLD_SHA" ]]
        grep -F "$root/$OLD_SHA/compose.yml" "$TRACE" | grep -q ' up '
        grep -q 'Deployment failed. Restoring the previous Compose release.' /tmp/case-output
        if [[ "$MODE" == smoke ]]; then grep -q '/api/auth/me' "$TRACE"; fi
    fi
    printf 'DEPLOY_CONTRACT_%s_PASS\n' "${MODE^^}"
done
printf 'DEPLOY_CONTRACT_ALL_PASS\n'
