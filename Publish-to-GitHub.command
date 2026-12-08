#!/bin/sh
set -eu
cd "$(dirname "$0")"
root=$PWD
repo=Roman178/wear-codec-poc
version=0.1.1
tag="v$version-experimental"
stage="$root/diagnostics/private/publication-stage"
umask 077
mkdir -p "$root/diagnostics/private"
status_file="$root/diagnostics/private/publication-status.txt"
finish() {
    code=$?
    trap - EXIT
    if [ "$code" -ne 0 ]; then
        echo "Publication stopped. You can share the error text, but keep credentials private."
        echo "Publication stopped with exit code $code." >> "$status_file"
    fi
    printf '\nPress Enter to close. '
    read -r close_window || true
    exit "$code"
}
trap finish EXIT

export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"
command -v gh >/dev/null 2>&1 || { echo "GitHub CLI is required: https://cli.github.com"; exit 1; }
login=$(gh api user --jq .login 2>/dev/null) || {
    echo "GitHub CLI needs a browser sign-in. Sign in as Roman178 when the browser opens."
    gh auth login --hostname github.com --web --git-protocol https
    login=$(gh api user --jq .login)
}
[ "$login" = Roman178 ] || { echo "Current GitHub account is $login. Expected Roman178."; exit 1; }
echo "Authenticated as $login." > "$status_file"
echo "Publishing https://github.com/$repo as a public experimental project."
if [ -f LICENSE ]; then
    head -3 LICENSE
else
    echo "No open-source license selected. Publishing source with the author's default rights."
fi
python3 scripts/package-release.py

mkdir -p "$stage"
if [ ! -d "$stage/.git" ]; then
    git -C "$stage" init -b main
    account_id=$(gh api user --jq .id)
    git -C "$stage" config user.name Roman178
    git -C "$stage" config user.email "$account_id+Roman178@users.noreply.github.com"
fi
if ! git -C "$stage" remote get-url origin >/dev/null 2>&1; then
    gh repo create "$repo" --public --source "$stage" --remote origin \
        --description "Experimental Galaxy Watch Bluetooth audio diagnostics and per-headphone SBC workaround"
fi
remote=$(git -C "$stage" remote get-url origin)
if [ "$remote" = "git@github.com:$repo.git" ]; then
    git -C "$stage" remote set-url origin "https://github.com/$repo.git"
    remote="https://github.com/$repo.git"
fi
[ "$remote" = "https://github.com/$repo.git" ] || [ "$remote" = "https://github.com/$repo" ] || {
    echo "Unexpected staging remote: $remote"; exit 1;
}
# Refuse to overwrite source updates made elsewhere since the last publication.
remote_refs=$(git -C "$stage" -c credential.helper= \
    -c 'credential.https://github.com.helper=!gh auth git-credential' \
    ls-remote origin refs/heads/main)
remote_head=$(printf '%s\n' "$remote_refs" | awk '{print $1}')
local_head=$(git -C "$stage" rev-parse --verify HEAD 2>/dev/null || true)
if [ -n "$remote_head" ]; then
    if [ -z "$local_head" ] || ! git -C "$stage" merge-base --is-ancestor "$remote_head" "$local_head"; then
        echo "Remote main has changes missing from this staging checkout. Reconcile them before publishing."
        exit 1
    fi
fi
python3 scripts/sync-publication.py "artifacts/release/wear-codec-$version-source.zip" "$stage"
git -C "$stage" add -A
if ! git -C "$stage" diff --cached --quiet; then
    git -C "$stage" commit -m "Translate project documentation and launchers into English"
fi
git -C "$stage" -c credential.helper= \
    -c 'credential.https://github.com.helper=!gh auth git-credential' push -u origin main
echo "Source pushed to https://github.com/$repo" >> "$status_file"
commit=$(git -C "$stage" rev-parse HEAD)

if gh release view "$tag" --repo "$repo" --json isDraft > "$root/diagnostics/private/release-state.json" 2>/dev/null; then
    draft=$(gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft)
    [ "$draft" = true ] || {
        echo "Release already published at https://github.com/$repo/releases/tag/$tag"
        echo "Release already published." >> "$status_file"
        exit 0
    }
else
    gh release create "$tag" --repo "$repo" --target "$commit" --draft --prerelease \
        --title "Wear Codec PoC $version experimental" --notes-file "$root/docs/RELEASE-NOTES.md"
fi
gh release upload "$tag" --repo "$repo" --clobber \
    "$root/artifacts/release/wear-codec-$version-windows.zip" \
    "$root/artifacts/release/wear-codec-$version-macos.zip" \
    "$root/artifacts/release/wear-codec-$version-linux.zip" \
    "$root/artifacts/release/wear-codec-$version-source.zip" \
    "$root/artifacts/release/SHA256SUMS.txt"
gh release edit "$tag" --repo "$repo" --draft=false
gh repo view "$repo" --json url,visibility > "$root/diagnostics/private/published-repo.json"
gh release view "$tag" --repo "$repo" --json url,isDraft,isPrerelease,assets > "$root/diagnostics/private/published-release.json"
echo "Published https://github.com/$repo/releases/tag/$tag" | tee -a "$status_file"
