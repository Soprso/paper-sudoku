#!/usr/bin/env bash
# Run locally with Gradle 9.4.1, JDK 21 and authenticated gh. Commit the resulting
# Dockerfile to deploy. For rollback restore the Dockerfile from a prior runtime release.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
repo=Soprso/paper-sudoku
revision=$(git rev-parse HEAD)
tag=backend-$revision
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Build precisely the tagged sources, without local files or previous task outputs.
git archive "$revision" championship-server championship app/src/main/java | tar -xC "$tmp"
(
    cd "$tmp"
    gradle -p championship-server --no-daemon --max-workers=2 test :championship:test installDist
    for module in championship-server championship; do
        test -n "$(find "$module/build/test-results/test" -name 'TEST-*.xml' -print -quit)"
    done
    cd championship-server/build/install/championship-server
    tar --sort=name --mtime=@0 --owner=0 --group=0 --mode='a+rX' -czf "$tmp/runtime.tar.gz" lib/*.jar
)
digest=$(sha256sum "$tmp/runtime.tar.gz" | cut -d' ' -f1)
gh release create "$tag" "$tmp/runtime.tar.gz" --repo "$repo" --target "$revision" \
    --latest=false --title "Backend ${revision:0:12}" \
    --notes "Source: $revision. Backend and Championship tests passed. SHA256: $digest"

# Verify the same anonymous download that Render will use before updating the pins.
curl --fail --silent --show-error --location --proto '=https' --retry 3 \
    "https://github.com/$repo/releases/download/$tag/runtime.tar.gz" |
    cmp "$tmp/runtime.tar.gz" -
sed -i -e "s/^ARG SOURCE_REVISION=.*/ARG SOURCE_REVISION=$revision/" \
    -e "s/^ADD --checksum=sha256:[^ ]*/ADD --checksum=sha256:$digest/" \
    -e "s/^LABEL org.opencontainers.image.revision=.*/LABEL org.opencontainers.image.revision=\"$revision\"/" \
    championship-server/Dockerfile
