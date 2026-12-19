#!/usr/bin/env bash
# Fails unless release/NOTES.md reads as plain, general notes: the release's name, then New, Better and Fixed (only
# those with lines, in that order), each at most three short sentences about the app, none addressed to the reader.
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."

notes=release/NOTES.md
errors=()
heading=""
rank=0
count=0
n=0

ends_heading() {
  if [[ -n "$heading" ]] && ((count == 0)); then errors+=("'## $heading' has no lines"); fi
}

while IFS= read -r line || [[ -n "$line" ]]; do
  n=$((n + 1))
  if ((n == 1)); then
    [[ "$line" == "# "?* ]] || errors+=("line 1: '# ' and the release's name")
    continue
  fi
  case "$line" in
    "") ;;
    "## New" | "## Better" | "## Fixed")
      ends_heading
      heading=${line#"## "}
      case "$heading" in New) next=1 ;; Better) next=2 ;; Fixed) next=3 ;; esac
      ((next > rank)) || errors+=("line $n: New, Better and Fixed, each once and in that order")
      rank=$next
      count=0
      ;;
    "- "*)
      text=${line#"- "}
      count=$((count + 1))
      [[ -n "$heading" ]] || errors+=("line $n: under New, Better or Fixed")
      ((count <= 3)) || errors+=("line $n: three lines at most under $heading")
      words=$(wc -w <<< "$text")
      ((words <= 10)) || errors+=("line $n: $words words, ten at most")
      [[ "$text" =~ ^[A-Z].*\.$ ]] || errors+=("line $n: one sentence, from a capital to a full stop")
      if grep -qiwE "you|your|yours|yourself" <<< "$text"; then
        errors+=("line $n: what changed in the app, not 'you'")
      fi
      if [[ "$text" == *[:\;\(\)]* ]]; then errors+=("line $n: no details: no colon, semicolon or brackets"); fi
      ;;
    *) errors+=("line $n: only '## New', '## Better', '## Fixed' and lines starting '- '") ;;
  esac
done < "$notes"
ends_heading
((rank > 0)) || errors+=("no '## New', '## Better' or '## Fixed'")

if ((${#errors[@]})); then
  for error in "${errors[@]}"; do echo "::error file=$notes::$error"; done
  exit 1
fi
echo "$notes reads plainly"
