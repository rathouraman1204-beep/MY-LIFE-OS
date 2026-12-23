#!/system/bin/sh
# Optional, read-only. Run through adb shell on a personal preview install.
# Print only the status for Life OS. No app content or other service names.
pkg=life.os.mobile.preview
component="$pkg/life.os.mobile.FeedBlocker"

access_state() {
  list=$(settings --user current get secure enabled_accessibility_services 2>/dev/null) || { echo unknown; return; }
  case ":$list:" in
    *":$component:"*) echo enabled ;;
    :null:|::) echo empty-list ;;
    *" "*|*Exception*|*Error*) echo unknown ;;
    *"/"*) echo off ;;
    *) echo unknown ;;
  esac
}

exit_reason() {
  # Android 11+. Never emit raw dumpsys data or exception descriptions.
  dumpsys activity exit-info "$pkg" 2>/dev/null |
    sed -n 's/.* reason=\([0-9][0-9]*\).*/\1/p' | head -n 1
}

prior=
previous_pid=
round=0
while [ "$round" -le 180 ]; do
  access=$(access_state)
  pid=$(pidof "$pkg" 2>/dev/null)
  if [ -z "$pid" ]; then
    process=not-visible
  elif [ -n "$previous_pid" ] && [ "$pid" != "$previous_pid" ]; then
    process=changed
  else
    process=present
  fi
  if [ "$access/$process" != "$prior" ]; then
    reason=$(exit_reason)
    case "$reason" in
      3) exit_label=low-memory ;;
      4|5) exit_label=crash ;;
      6) exit_label=not-responding ;;
      9) exit_label=resource-limit ;;
      10|11) exit_label=user-stop-reported ;;
      8) exit_label=permission-change ;;
      16) exit_label=app-updated ;;
      *) exit_label=other-or-unavailable ;;
    esac
    echo "$(date +%H:%M:%S)  accessibility=$access  process=$process  latest-recorded-exit=$exit_label"
    prior="$access/$process"
  fi
  previous_pid="$pid"
  round=$((round+1))
  if [ "$round" -le 180 ]; then sleep 5; fi
done
echo "Finished checking Life OS."
