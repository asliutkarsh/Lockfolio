#!/usr/bin/env bash
# Sets up this repository on GitHub: how pull requests are merged, the rules for main and for released versions, private
# reports of security problems, and the key that releases are signed with.
#
#   bash tools/setup_github.sh
#
# It needs the GitHub CLI (https://cli.github.com), signed in with "gh auth login" as an owner of the repository, and
# keytool, which comes with Java and with Android Studio. On Windows, run it in Git Bash.
# It can run again at any time: settings are brought up to date, and a key that is there already is never replaced.
set -euo pipefail
cd "$(dirname "$0")/.."

stop() { echo "$*" >&2; exit 1; }
sha256() { if command -v sha256sum > /dev/null; then sha256sum; else shasum -a 256; fi | cut -d ' ' -f 1; }

command -v gh > /dev/null || stop "Install the GitHub CLI first: https://cli.github.com"
gh auth status > /dev/null 2>&1 || stop "Sign in first: gh auth login"
repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
[ "$(gh api "repos/$repo" --jq .permissions.admin)" = true ] || stop "Only an owner of $repo can do this"
echo "Setting up $repo"

echo "- Every pull request becomes one commit with its title, and its branch is deleted"
gh api --silent -X PATCH "repos/$repo" -F allow_squash_merge=true -F allow_rebase_merge=true -F allow_merge_commit=false \
  -F delete_branch_on_merge=true -F allow_auto_merge=true -f squash_merge_commit_title=PR_TITLE -f squash_merge_commit_message=COMMIT_MESSAGES \
  -f description="Your ID documents, bank cards, insurance papers and warranties, encrypted on your phone. An Android app that cannot go online."
gh api --silent -X PUT "repos/$repo/topics" -f "names[]=android" -f "names[]=kotlin" -f "names[]=jetpack-compose" \
  -f "names[]=encryption" -f "names[]=privacy" -f "names[]=offline" -f "names[]=document-vault"

echo "- Security problems can be reported privately, and libraries with known ones are updated"
gh api --silent -X PUT "repos/$repo/private-vulnerability-reporting"
gh api --silent -X PUT "repos/$repo/vulnerability-alerts"
gh api --silent -X PUT "repos/$repo/automated-security-fixes"

echo "- Workflows may only read, unless they say otherwise"
gh api --silent -X PUT "repos/$repo/actions/permissions/workflow" -f default_workflow_permissions=read -F can_approve_pull_request_reviews=false

for file in .github/rulesets/*.json; do
  name=$(sed -n 's/^  "name": "\(.*\)",$/\1/p' "$file")
  id=$(gh api "repos/$repo/rulesets" --jq ".[] | select(.name == \"$name\") | .id")
  if [ -n "$id" ]; then
    gh api --silent -X PUT "repos/$repo/rulesets/$id" --input "$file"
  else
    gh api --silent -X POST "repos/$repo/rulesets" --input "$file"
  fi
  echo "- The rules for \"$name\" are in force"
done

# Not in one line with the question: if GitHub does not answer, this has to stop here, and not make another key.
secrets=$(gh secret list --repo "$repo")
if grep -q '^SIGNING_KEY_BASE64[[:space:]]' <<< "$secrets"; then
  echo "- The signing key is there already"
  exit
fi

keytool=
for place in "$(command -v keytool || true)" "${JAVA_HOME:-/none}/bin/keytool" \
  "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool" "/c/Program Files/Android/Android Studio/jbr/bin/keytool"; do
  # On a Mac without Java there is a keytool that only says so.
  if [ -n "$place" ] && "$place" -help > /dev/null 2>&1; then keytool=$place; break; fi
done
[ -n "$keytool" ] || stop "Everything else is done, but the signing key needs keytool. Install Java, or set JAVA_HOME, and run this again"

key="$HOME/paperkeep-release.p12"
echo
if [ -e "$key" ]; then
  echo "The signing key is $key"
  read -rsp "Its password: " KEY_PASSWORD; echo
else
  echo "Now the signing key. It will be $key"
  read -rsp "Choose a password for it, with 12 characters or more: " KEY_PASSWORD; echo
  [ "${#KEY_PASSWORD}" -ge 12 ] || stop "That is too short"
  read -rsp "The same once more: " again; echo
  [ "$again" = "$KEY_PASSWORD" ] || stop "That is not the same"
fi
export KEY_PASSWORD
if [ ! -e "$key" ]; then
  (umask 077; "$keytool" -genkeypair -keystore "$key" -storetype PKCS12 -storepass:env KEY_PASSWORD -alias paperkeep \
    -keyalg RSA -keysize 4096 -validity 10000 -dname CN=Paperkeep)
fi
"$keytool" -list -keystore "$key" -storepass:env KEY_PASSWORD -alias paperkeep > /dev/null || stop "This password does not open $key"
fingerprint=$("$keytool" -exportcert -keystore "$key" -storepass:env KEY_PASSWORD -alias paperkeep 2> /dev/null | sha256)

printf %s "$KEY_PASSWORD" | gh secret set SIGNING_PASSWORD --repo "$repo"
base64 < "$key" | gh secret set SIGNING_KEY_BASE64 --repo "$repo"

echo
echo "Done. Keep a copy of $key and its password somewhere safe, and not only on this computer."
echo "Without them there can never be an update of the app."
echo
echo "Its fingerprint, for .github/signing-certificate.sha256. It is not a secret:"
echo "$fingerprint"
