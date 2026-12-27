# Space Grunts 2 for PortMaster

Runs [Orangepixel](https://orangepixel.net/)'s Space Grunts 2 on PortMaster's Java 17 and Weston runtimes, with a
small host program (`runtime/`, source included) that handles the display and the controls.

**No game files are included.** Copy `spacegrunts2.dat` (or `spacegrunts2.jar`) from your own copy of the game into
`spacegrunts2/gamedata/`.

## Installing

1. Copy `Space Grunts 2.sh` and the `spacegrunts2` folder into your ports folder.
2. Copy the game file as described above.
3. Be online for the first launch: PortMaster downloads `weston_pkg_0.2` and
   `zulu17.54.21-ca-jre17.0.13-linux`. It needs an up-to-date PortMaster.

## Settings

`settings.txt` sets the resolution, the menu size, gamepad or keyboard input, and how long a direction is held before
you keep walking.

Select + Start quits. Saves are in `saves/`, the last run's log is `log.txt`.
