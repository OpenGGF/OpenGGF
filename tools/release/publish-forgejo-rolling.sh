#!/usr/bin/env bash
set -euo pipefail

: "${FORGEJO_API:?Missing Forgejo API URL}" "${FORGEJO_TOKEN:?Missing Forgejo token}"
case "${GITHUB_REF_NAME}:${RELEASE_TAG}" in
  develop:multi-dev-latest|next:multi-next-latest) ;;
  *) echo "Invalid rolling release tag for $GITHUB_REF_NAME" >&2; exit 1 ;;
esac

releases="$FORGEJO_API/repos/$GITHUB_REPOSITORY/releases"
asset=openggf-racing-server.zip
archive="target/$asset"

api() {
  curl --silent --show-error --fail-with-body --max-time 300 \
    -H "Authorization: token $FORGEJO_TOKEN" "$@"
}

# The rolling releases were migrated with their tags. Require the matching
# prerelease before changing any assets or moving the tag.
release=$(api "$releases/tags/$RELEASE_TAG")
id=$(jq -er --arg tag "$RELEASE_TAG" 'select(.tag_name == $tag and .prerelease and (.draft | not)) | .id' <<< "$release")
old_ids=$(jq -r --arg asset "$asset" '.assets[] | select(.name == $asset) | .id' <<< "$release")
pending="$asset.pending-$GITHUB_RUN_ID"
# Upload first so an interrupted upload leaves the current download available.
new_id=$(api --form "attachment=@$archive" "$releases/$id/assets?name=$pending" | jq -er '.id')
while IFS= read -r old_id; do
  if [[ -n "$old_id" ]]; then
    api -X DELETE "$releases/$id/assets/$old_id"
  fi
done <<< "$old_ids"
api -X PATCH -H 'Content-Type: application/json' \
  --data "$(jq -nc --arg name "$asset" '{name:$name}')" "$releases/$id/assets/$new_id" >/dev/null
git push --force origin "${GITHUB_SHA}:refs/tags/${RELEASE_TAG}"
