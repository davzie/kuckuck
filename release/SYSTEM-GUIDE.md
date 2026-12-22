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

**Built in (experimental):** `entsperren.sh` (the assistant offers it when the gate is active) runs exactly these steps, checked one
by one: check OEM unlocking → `fastboot flashing unlock` (erases all data) → full backup via lk2nd (`sicherung/`: boot,
recovery, system, vendor + checksums) → patch the gate in the **copy** of your system (remowashere's scripts from the fork
`moschle/punkt-mp02-gen1-unlock`, folder `unlock/`) → flash → test install.
Needed on the computer: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` is bundled for Apple-silicon Macs.
Tested with stand-ins and the backup of a real MP02 (result byte-identical to the patch that ran on the device); the
automated run is new, so please report how it goes. Before flashing it also checks: firmware matches the backup, only
services.jar changed (1 byte of code), battery ≥ 70 %, lk2nd checksum. If power or the cable fails while system is being
flashed, or Android does not start, there is no known fastboot key on the MP02 – only emergency mode via the board.

Then start the assistant. The following repairs (level 2) remain optional.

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
| Wi-Fi calling (opt-in) | calls over Wi-Fi where the mobile network is weak; the assistant asks before flashing and turns the setting on afterwards (Wi-Fi preferred). `deinstallieren.sh` turns it off, `zurueck.sh` removes it with the image. Shown on one MP02 with Deutsche Telekom and Wi-Fi at about −73 dBm or better; other carriers and emergency calls over Wi-Fi untested. Keep a second way to call for help | `sys/wlancall.sh` |
| Quiet mode switches off mobile data | needs system rights for the Helper | `patch/system_apps.sh` |

Steps: back up the image → a script builds the changed image → `sys/system_flash.sh <image>` flashes it via lk2nd.

## Language

kuckuck's own apps follow the phone's language: German if the phone is set to German, otherwise English. No
system change is needed for that.

Punkt's own apps (Settings, Camera, Music etc.) are only partly translated. The German texts for them come as a
translation overlay in the vendor image (`overlay/vendor_build.sh`, texts in `overlay/de.json`). This overlay only
matters on phones set to German; on English phones Punkt's apps stay English. The installer does not flash it.
