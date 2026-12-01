#!/usr/bin/env bash
set -euo pipefail

# Keep this selection aligned with the Publish steps in the release and CI workflows.
# Only modules that have a `publish` task (publish = true) are published; others, like
# benchmarks, still report placeholder pomSettings (e.g. dummy_3) and must be skipped.
published=$(
  deder plan -t publish -m '~%-test%' -m '~examples%' --format=json \
    | jq -er 'flatten | map(select(endswith(".publish")) | sub("\\.publish$"; ""))
      | if length == 0 then error("No published modules found") else .[] end'
)
module_args=()
for m in $published; do module_args+=(-m "$m"); done
poms=$(deder exec -t pomSettings "${module_args[@]}" --format=json)
coordinates=$(jq -er '
  if (.failures | length) > 0 then error("Failed to resolve release coordinates") else . end
  | [.results[] | select(. != null) | "\(.groupId):\(.artifactId):\(.version)"]
  | unique
  | if length == 0 then error("No release coordinates found") else join("\n") end
' <<< "$poms")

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
  if jq -e 'any(.results[]; . != null and (.version | endswith("-SNAPSHOT")))' <<< "$poms" > /dev/null; then
    echo
    echo 'For these snapshot versions, add the snapshot repository if needed:'
    echo 'https://central.sonatype.com/repository/maven-snapshots/'
  fi
  echo '```'
} | tee "${GITHUB_STEP_SUMMARY:-/dev/null}"
