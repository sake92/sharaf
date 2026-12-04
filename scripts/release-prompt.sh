#!/usr/bin/env bash
set -euo pipefail

# Usage: release-prompt.sh <publish.json>
# <publish.json> is the output of `deder exec -t publish ... --format=json`; the publish
# task returns the published groupId/artifactId/version of every module it published.
publish_json="${1:?Usage: $0 <publish.json>}"

coordinates=$(jq -er '
  if (.failures | length) > 0 then error("Publish reported failures") else . end
  | [.results[] | select(. != null) | "\(.groupId):\(.artifactId):\(.version)"]
  | unique
  | if length == 0 then error("No published coordinates found") else join("\n") end
' "$publish_json")

{
  echo '## Dependency update prompt'
  echo
  echo '```text'
  echo "Update this project's existing Sharaf, Formson, Querson, and Validson dependencies to the versions below."
  echo 'Use the Maven coordinates matching its Scala version and platform; only update dependencies it already uses.'
  echo 'Update the build configuration and run the relevant compile and test checks.'
  echo
  echo 'Published Maven coordinates (groupId:artifactId:version):'
  echo "$coordinates"
  if jq -e 'any(.results[]; . != null and (.version | endswith("-SNAPSHOT")))' "$publish_json" > /dev/null; then
    echo
    echo 'For these snapshot versions, add the snapshot repository if needed:'
    echo 'https://central.sonatype.com/repository/maven-snapshots/'
  fi
  echo '```'
} | tee "${GITHUB_STEP_SUMMARY:-/dev/null}"
