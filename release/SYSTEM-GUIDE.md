# Unlocking and system repairs (advanced)

*Deutsch: [ANLEITUNG-SYSTEM.md](ANLEITUNG-SYSTEM.md)*

These repairs change Punkt's system itself. We do not distribute any Punkt software; the scripts build the
changes into **the images of your own phone**. Requirements: unlocked bootloader, lk2nd, a backup of your
device's `system.img`, `vendor.img` and `boot.img`.

## Required for everything: unlock the phone

Even the apps (level 1) need an unlocked phone. Punkt's firmware is a `user` build (`ro.build.type=user`) and
refuses `adb install` with `INSTALL_FAILED_NOT_SUPPORT`: the gate sits in `PackageManagerShellCommand.isAllowed()`
in `services.jar`. The assistant tries this right at the start with a small app and stops with a pointer to this
guide if the gate is still active.

The whole way was found and written up by **remowashere** (MIT licence) – many thanks:
**https://github.com/remowashere/punkt-mp02-gen1-unlock**

1. Unlock the bootloader.
2. lk2nd for the MP02: lk2nd 23.1, adapted with the script `scripts/patch_lk2nd_dtb.py` from remowashere's guide.
   Our `lk2nd.img` is byte-identical to the output of that script. Check:
   `shasum -a 256 lk2nd.img` (Mac) or `sha256sum lk2nd.img` (Linux) must give:
   `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`
3. Remove the install gate in `services.jar` as described in the guide.

**Built in (experimental):** `entsperren.sh` (the assistant offers it when the gate is active; in English: `./unlock.sh`,
`./unlock.sh --help` explains the run) runs exactly these steps, checked one by one: check OEM unlocking → open **both**
bootloader locks, `fastboot flashing unlock` and `fastboot flashing unlock_critical` (each erases all data) → full backup via lk2nd (`sicherung/`: boot,
recovery, system, vendor + checksums) → patch the gate in the **copy** of your system (remowashere's scripts from the fork
`moschle/punkt-mp02-gen1-unlock`, folder `unlock/`) → flash → test install.
Needed on the computer: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` is bundled for Apple-silicon Macs.
Tested with stand-ins and the backup of a real MP02 (result byte-identical to the patch that ran on the device); the
automated run is new, so please report how it goes. Before flashing it also checks: firmware matches the backup, only
services.jar changed (1 byte of code), battery ≥ 70 %, lk2nd checksum. If power or the cable fails while system is being
flashed, or Android does not start, there is no known fastboot key on the MP02 – only emergency mode via the board.

Then start the assistant. The following repairs (level 2) remain optional.

### Learnt on a second MP02 (22 Dec 2026, firmware EU.02.01.0091)

remowashere's guide assumes `fastboot boot` works once the bootloader is unlocked. On this phone it did not. What
happened, and what the scripts now do about it:

| Symptom | Cause | Fix |
|---|---|---|
| Phone charges, but the Mac sees no device at all (`system_profiler SPUSBDataType` lists no phone) | Charge-only USB cable | Use a data cable. The scripts point this out after 20 s of waiting. |
| `lk2nd did not start`; by hand: `fastboot boot lk2nd.img` → `FAILED (remote: 'unlock device to use this command')`, although `fastboot getvar unlocked` says `yes` | The bootloader has a **second lock**. `fastboot oem device-info` shows `Device unlocked: true` but `Device critical unlocked: false`. `fastboot boot` needs both. | `fastboot flashing unlock_critical` (erases the phone once more). `entsperren.sh` reads both locks in the bootloader, shows them and opens whichever is closed. |
| `fastboot flashing unlock_critical` → `FAILED (remote: 'oem unlock is not allowed')`, `get_unlock_ability: 0` | "OEM unlocking" is off again: **every** erase (lock 1 or lock 2) switches it off | Settings › System › Developer options › "OEM unlocking" on. The script waits until it is on. |
| `tools/vdexExtractor` missing | The bundled file had disappeared (cause unknown) | `entsperren.sh` offers to build it. By hand: `git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout 78f283b60ab6991fa27eeaff7d7be16409401c08 && make -C vdexExtractor/src CC=clang CFLAGS="-std=gnu99 -O2 -Wno-error -Wno-everything -c"`, then copy `vdexExtractor/bin/vdexExtractor` into `tools/`. Its own `make.sh` fails on current clang (`-Werror`, `-Warray-parameter`). |
| `adb install` hangs without any message right after the first start of the patched system | The phone is still busy after its first start | The script waits until the phone has been up for 3 minutes, then tries with a time limit, up to three times. |

Order that worked: lock 1 (`unlock`) → set the phone up again, OEM unlocking on → lock 2 (`unlock_critical`) → set up again,
OEM unlocking on → `fastboot boot lk2nd.img` → backup → patch → `fastboot flash system` → read back with `fastboot fetch system`
and compare byte for byte (identical) → reboot (48 s). Whether lock 2 can be opened before lock 1, saving one erase,
has not been tried. The window assistant (`MP02 einrichten.app`) now also checks lock 2 and that lk2nd really runs
before flashing, and says "nothing was flashed" instead of "flashing failed" when it stops there.

## Level 2: repairs

**Advanced users only.** A mistake can cause a boot loop. **No key combination for fastboot is known** on the
MP02: at power-on the bootloader only reads the power key and the volume-down input of the power chip, not the
keypad. If Android no longer starts, the phone is hard to recover without a repair shop.

That is why the assistant only flashes when everything for the way back is in place:
- a folder `sicherung/` next to the assistant with `system.img`, `vendor.img`, `boot.img` from the unchanged phone
  and `pruefsummen.txt` (create it right after the backup: `shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt`)
- battery at least 50 %, phone on the cable
- "OEM unlocking" on (developer options; after a factory reset it is off again)

**Way back only with `zurueck.sh`.** It restores boot, system and vendor from `sicherung/` and erases userdata
and cache in the same fastboot session. Restoring only system/vendor and keeping the data can cause exactly the
boot loop you cannot get out of.

| Repair | Effect | Script |
|---|---|---|
| Touch mode off | the first key press is no longer swallowed | `overlay/system_build.sh` |
| Doze on | deep sleep when idle (Punkt had switched it off entirely) | `overlay/system_build.sh` |
| Battery warning 20 %, darkest brightness | | `overlay/system_build.sh` |
| Lock screen clock every minute | instead of every second | `sys/dexwechsel.sh` (SystemUI) |
| kuckuck start screen: owl and lettering, the cuckoo call starts with the first frame | included in the package; the assistant puts it into `system.img` before flashing. Sound: Punkt's "Koko", read from your own image (needs ffmpeg, otherwise silent) | `sys/startbild.sh` |
| Quiet mode switches off mobile data | needs system rights for the Helper | `patch/system_apps.sh` |

Steps: back up the image → a script builds the changed image → `sys/system_flash.sh <image>` flashes it via lk2nd.

## Language

kuckuck's own apps follow the phone's language: German if the phone is set to German, otherwise English. No
system change is needed for that.

Punkt's own apps (Settings, Camera, Music etc.) are only partly translated. The German texts for them come as a
translation overlay in the vendor image (`overlay/vendor_build.sh`, texts in `overlay/de.json`). This overlay only
matters on phones set to German; on English phones Punkt's apps stay English. The installer does not flash it.
