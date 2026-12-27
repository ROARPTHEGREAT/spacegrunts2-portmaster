#!/bin/bash
XDG_DATA_HOME=${XDG_DATA_HOME:-$HOME/.local/share}
scriptdir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [ -d "/opt/system/Tools/PortMaster/" ]; then
  controlfolder="/opt/system/Tools/PortMaster"
elif [ -d "/opt/tools/PortMaster/" ]; then
  controlfolder="/opt/tools/PortMaster"
elif [ -d "$XDG_DATA_HOME/PortMaster/" ]; then
  controlfolder="$XDG_DATA_HOME/PortMaster"
elif [ -d "$scriptdir/PortMaster/" ]; then
  controlfolder="$scriptdir/PortMaster" # Anbernic stock OS mod: Roms/PORTS/PortMaster
elif [ -d "/mnt/mmc/Roms/PORTS/PortMaster/" ]; then
  controlfolder="/mnt/mmc/Roms/PORTS/PortMaster"
elif [ -d "/mnt/sdcard/Roms/PORTS/PortMaster/" ]; then
  controlfolder="/mnt/sdcard/Roms/PORTS/PortMaster"
else
  controlfolder="/roms/ports/PortMaster"
fi

source "$controlfolder/control.txt"
[ -f "$controlfolder/mod_${CFW_NAME}.txt" ] && source "$controlfolder/mod_${CFW_NAME}.txt"
get_controls

# Stock OS runs ports from Roms/PORTS, which PortMaster's $directory does not describe,
# so prefer the folder next to this script. muOS and others keep them apart.
GAMEDIR="$scriptdir/spacegrunts2"
[ -d "$GAMEDIR/runtime" ] || GAMEDIR="/${directory#/}/ports/spacegrunts2"
SAVEDIR="$GAMEDIR/saves"
CACHEDIR="$GAMEDIR/cache"
weston_dir="/tmp/weston"
weston_runtime="weston_pkg_0.2"
java_runtime="zulu17.54.21-ca-jre17.0.13-linux"
export JAVA_HOME="/tmp/javaruntime"

cd "$GAMEDIR" || exit 1
> "$GAMEDIR/log.txt" && exec > >(tee "$GAMEDIR/log.txt") 2>&1

fail() {
  echo "ERROR: $1"
  pm_message "Space Grunts 2: $1"
  sleep 6
  exit 1
}

$ESUDO mkdir -p "$SAVEDIR" "$CACHEDIR"
[ -n "$GPTOKEYB2" ] || fail "This port needs the latest PortMaster, see https://portmaster.games/"

# The Windows/GOG build calls the game archive .dat, other builds may ship a .jar.
GAMEFILE=""
for f in "$GAMEDIR/gamedata/spacegrunts2.dat" "$GAMEDIR/gamedata/spacegrunts2.jar"; do
  [ -f "$f" ] && GAMEFILE="$f" && break
done
[ -n "$GAMEFILE" ] || fail "Copy spacegrunts2.dat from your game folder to ports/spacegrunts2/gamedata/"

mount_runtime() { # name, mountpoint
  if [ ! -f "$controlfolder/libs/$1.squashfs" ]; then
    [ -f "$controlfolder/harbourmaster" ] || fail "This port needs the latest PortMaster, see https://portmaster.games/"
    $ESUDO "$controlfolder/harbourmaster" --quiet --no-check runtime_check "$1.squashfs"
  fi
  [ -f "$controlfolder/libs/$1.squashfs" ] || fail "Runtime $1 is missing. Connect to Wi-Fi and start the game again."
  $ESUDO mkdir -p "$2"
  if [[ "$PM_CAN_MOUNT" != "N" ]]; then
    $ESUDO umount "$2" 2>/dev/null || true
  fi
  $ESUDO mount "$controlfolder/libs/$1.squashfs" "$2" || fail "Cannot mount runtime $1"
}
mount_runtime "$weston_runtime" "$weston_dir"
mount_runtime "$java_runtime" "$JAVA_HOME"
export PATH="$JAVA_HOME/bin:$PATH"

# Optional user settings, see README.md
resolution="auto"
ui_height=0
input="gamepad"
hold_delay=15
[ -f "$GAMEDIR/settings.txt" ] && source <(tr -d '\r' < "$GAMEDIR/settings.txt")

size="$resolution"
[ "$size" = "auto" ] && size="${DISPLAY_WIDTH}x${DISPLAY_HEIGHT}"
display_env=()
java_opts=()
if [[ "$size" =~ ^([1-9][0-9]{2,3})x([1-9][0-9]{2,3})$ ]]; then
  display_env=("WESTON_HEADLESS_WIDTH=${BASH_REMATCH[1]}" "WESTON_HEADLESS_HEIGHT=${BASH_REMATCH[2]}")
  java_opts=("-Dsg2.width=${BASH_REMATCH[1]}" "-Dsg2.height=${BASH_REMATCH[2]}")
fi
[[ "$ui_height" =~ ^[0-9]+$ ]] || ui_height=0
[[ "$hold_delay" =~ ^[0-9]{1,3}$ ]] || hold_delay=15
java_opts+=("-Dsg2.holdDelay=$hold_delay")
echo "Firmware: $CFW_NAME, device: $DEVICE_NAME, display: $size, input: $input"

export SDL_GAMECONTROLLERCONFIG="$sdl_controllerconfig"
export HOTKEY=back
if [ "$input" = "keyboard" ]; then
  java_opts+=("-Dsg2.keyboard=true")
  $GPTOKEYB2 java -c "$GAMEDIR/spacegrunts2.ini" &
else
  # Virtual Xbox 360 pad, read natively by the game
  $GPTOKEYB2 java -x &
fi
pm_platform_helper "$JAVA_HOME/bin/java"

$ESUDO env "${display_env[@]}" "CRUSTY_BLOCK_INPUT=1" \
  "LD_LIBRARY_PATH=$GAMEDIR/libs.${DEVICE_ARCH}:$LD_LIBRARY_PATH" \
  "$weston_dir/westonwrap.sh" headless noop kiosk crusty_glx_gl4es \
  "PATH=$JAVA_HOME/bin:$PATH" "JAVA_HOME=$JAVA_HOME" "HOME=$SAVEDIR" \
  "XDG_DATA_HOME=$SAVEDIR" "XDG_CONFIG_HOME=$SAVEDIR/config" \
  "XDG_CACHE_HOME=$CACHEDIR" "WAYLAND_DISPLAY=" \
  "$JAVA_HOME/bin/java" -Xms64m -Xmx256m -XX:+UseSerialGC \
  "-Duser.home=$SAVEDIR" "-Djava.io.tmpdir=$CACHEDIR" "-Dsg2.saves=$SAVEDIR" \
  -Dsg2.fullscreen=true "-Dsg2.uiHeight=$ui_height" "${java_opts[@]}" \
  -cp "$GAMEDIR/runtime/spacegrunts2-host.jar:$GAMEFILE" \
  org.portmaster.spacegrunts2.Main

$ESUDO "$weston_dir/westonwrap.sh" cleanup
if [[ "$PM_CAN_MOUNT" != "N" ]]; then
  $ESUDO umount "$weston_dir"
  $ESUDO umount "$JAVA_HOME"
fi
pm_finish
