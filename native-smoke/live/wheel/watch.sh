#!/usr/bin/env bash
# gamectl has no wheel. build: csc -out:wheel.exe wheel.cs (next to this file), then start it in the background before smoke.sh checks
# answers "LIVE_CHECK wheel xXyYnNrGAME_K" lines of smoke check runs (N: notches, m for minus) with real wheel messages
ROOT=${1:-/c/Modding/smoke/work-0.98.5a-rc6/dialogueeditor}
LIMIT=${2:-3600}
HERE=$(cd "$(dirname "$0")" && pwd)
start=$SECONDS
while (( SECONDS - start < LIMIT )); do
    [[ -f "$HERE/stop" ]] && { rm -f "$HERE/stop"; exit 0; }
    for L in "$ROOT"/slot*/run/logs/starsector.log; do
        [[ -f $L ]] || continue
        # a finished run leaves its log behind
        (( $(date +%s) - $(stat -c %Y "$L") < 60 )) || continue
        WORK=${L%/logs/starsector.log}
        while IFS= read -r name; do
            [[ -n $name ]] || continue
            [[ -f "$WORK/wheel-$name" ]] && continue
            spec=${name%_*}
            [[ $spec =~ ^x([0-9]+)y([0-9]+)n(m?)([0-9]+)r[0-9]+$ ]] || continue
            n=${BASH_REMATCH[4]}; [[ -n ${BASH_REMATCH[3]} ]] && n=-$n
            pid=$(cat "$WORK/game.pid" 2>/dev/null); [[ -n $pid ]] || continue
            GAMECTL_PID=$pid "$HERE/wheel.exe" "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}" "$n" || continue
            echo "$(date +%T) $WORK wheel $name -> $?" >> "$HERE/watch.log"
            : > "$WORK/wheel-$name"
            mkdir -p "$WORK/saves/common"; : > "$WORK/saves/common/livecheck_ack_wheel_$name.data"
        done < <(grep -a -o -E 'LIVE_CHECK wheel [a-z0-9_]+' "$L" 2>/dev/null | sed 's/LIVE_CHECK wheel //')
    done
    sleep 1
done
