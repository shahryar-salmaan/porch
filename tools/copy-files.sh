#!/usr/bin/env bash
# Copies every file that is still only at Supabase to Cloudflare, then compares them. Deletes and changes nothing.
# Run by .github/workflows/copy-files.yml; guide in cloudflare/README.md. Never print a file name: the logs are public.
set -euo pipefail
: "${FROM:?}" "${TO:?}"     # rclone places: FROM = porch:   TO = r2:porch-photos
bad=0
for bucket in photos chat-media bot-avatars; do   # never verification-ids
  # a file that is there already stays as it is
  rclone copy "$FROM$bucket" "$TO/$bucket" --ignore-existing --transfers 8 -q 2>/dev/null || { echo "$bucket could not be copied completely."; bad=1; }
  # every file at Supabase must be at Cloudflare with the same size
  work=$(mktemp)
  rclone check "$FROM$bucket" "$TO/$bucket" --one-way --size-only --missing-on-dst "$work" --differ "$work.2" -q 2>/dev/null || true
  missing=$(wc -l < "$work"); differ=$(cat "$work.2" 2>/dev/null | wc -l)
  total=$(rclone lsf -R --files-only "$FROM$bucket" | wc -l)
  echo "$bucket: $total files at Supabase, $missing missing at Cloudflare, $differ with another size."
  [ "$missing" = 0 ] && [ "$differ" = 0 ] || bad=1
  rm -f "$work" "$work.2"
done
[ "$bad" = 0 ] && echo "Every file is at Cloudflare." || { echo "Not finished. Nothing was lost; run it again."; exit 1; }
