#!/bin/bash
set -euo pipefail
umask 077
export HOME=/root

bundle=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
IFS= read -r commit < "$bundle/deploy/release-sha"
if [[ "$commit" == pending ]]; then
    echo "No published release in this source bundle. No deployment."
    exit 0
fi
[[ "$commit" =~ ^[0-9a-f]{40}$ ]]
if [[ $(readlink /var/lib/warehouse-deploy/current) == "/var/lib/warehouse-deploy/$commit" ]]; then
    echo "Release $commit is already running."
    exit 0
fi

payload=$(base64 -w0 "$bundle/docker-compose.yml")
exec bash "$bundle/scripts/deploy-ec2.sh" "$commit" \
    ghcr.io/maksimdarvinstudentesdc/intelligent-warehouse-slotting "$payload"
