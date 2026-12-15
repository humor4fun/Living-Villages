#!/bin/bash
set -euo pipefail
kit_dir="$(cd "$(dirname "$0")" && pwd)"
cd "$kit_dir"
echo 'Living Villages — Java 1.21.1 test kit'
echo 'First install Fabric Loader 0.16.14 and Fabric API 0.116.1+1.21.1.'
echo 'This helper copies the Living Villages JAR only. Worlds are never modified.'
/usr/bin/shasum -a 256 -c SHA256SUMS.txt
echo
echo 'Enter the GAME DIRECTORY for your separate Fabric test profile.'
echo 'Press Return for the official Launcher default directory.'
read -r -p 'Game directory: ' game_dir
if [[ -z "$game_dir" ]]; then game_dir="$HOME/Library/Application Support/minecraft"; fi
if [[ ! -d "$game_dir" ]]; then
  echo 'That game directory does not exist. Launch the test profile once, then try again.'
  exit 1
fi
mkdir -p "$game_dir/mods"
shopt -s nullglob
new_mods=("$kit_dir"/living-villages-java-*.jar)
if (( ${#new_mods[@]} != 1 )); then echo 'Expected exactly one project JAR in this kit.'; exit 1; fi
old_mods=("$game_dir"/mods/living-villages-java-*.jar)
if (( ${#old_mods[@]} )); then
  backup_dir="$game_dir/.living-villages-backups/$(date +%Y%m%d-%H%M%S)-$$"
  mkdir -p "$backup_dir"
  for old_mod in "${old_mods[@]}"; do mv "$old_mod" "$backup_dir/"; done
  echo "Previous Living Villages files backed up to: $backup_dir"
fi
cp "${new_mods[0]}" "$game_dir/mods/"
echo "Installed in: $game_dir/mods"
echo 'Launch Minecraft Java 1.21.1 with Fabric and matching Fabric API.'
echo 'Create a disposable world; use /livingvillages near three villagers.'
read -r -p 'Press Return to close.' ignored_reply
