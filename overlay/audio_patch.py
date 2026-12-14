"""Audio-Experimente fuer das Vendor-Abbild (nur zusammen mit Geraetetest und SIM einspielen).

1. USB-Headsets beim Telefonieren: Der Qualcomm-Audiotreiber des MP02 kann Gespraeche ueber USB
   (Pfad „voice-call usb-headphones“ ueber den AFE-Proxy, Geraete SND_DEVICE_OUT_VOICE_USB_HEADSET usw.),
   aber Punkts Audio-Richtlinie meldet USB nur im Musik-Modul an. Wir melden USB-Kopfhoerer und -Mikrofon
   zusaetzlich im Hauptmodul an, damit Android Gespraeche dorthin leiten darf.
2. Rauschunterdrueckung mit dem Rueckmikrofon (Fluence): ist vorbereitet (fluence.voicecall=true),
   aber durch fluencetype=none abgeschaltet. Wir schalten auf „fluence“ (zwei Mikrofone).

Aufruf: python3 audio_patch.py <eingang.xml> <ausgang.xml>   bzw.   --prop <build.prop ein> <aus>
"""
import sys

PORTS = '''
                <devicePort tagName="USB Device Out" type="AUDIO_DEVICE_OUT_USB_DEVICE" role="sink">
                    <profile name="" format="AUDIO_FORMAT_PCM_16_BIT"
                             samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                </devicePort>
                <devicePort tagName="USB Headset Out" type="AUDIO_DEVICE_OUT_USB_HEADSET" role="sink">
                    <profile name="" format="AUDIO_FORMAT_PCM_16_BIT"
                             samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                </devicePort>
                <devicePort tagName="USB Device In" type="AUDIO_DEVICE_IN_USB_DEVICE" role="source">
                    <profile name="" format="AUDIO_FORMAT_PCM_16_BIT"
                             samplingRates="8000,16000,48000" channelMasks="AUDIO_CHANNEL_IN_MONO"/>
                </devicePort>
                <devicePort tagName="USB Headset In" type="AUDIO_DEVICE_IN_USB_HEADSET" role="source">
                    <profile name="" format="AUDIO_FORMAT_PCM_16_BIT"
                             samplingRates="8000,16000,48000" channelMasks="AUDIO_CHANNEL_IN_MONO"/>
                </devicePort>
'''
ROUTES = '''
                <route type="mix" sink="USB Device Out"
                       sources="primary output,deep_buffer,compressed_offload,BT SCO Headset Mic,Telephony Rx"/>
                <route type="mix" sink="USB Headset Out"
                       sources="primary output,deep_buffer,compressed_offload,BT SCO Headset Mic,Telephony Rx"/>
'''

def policy(src, dst):
    s = open(src, encoding="utf-8").read()
    start = s.index('<module name="primary"')
    end = s.index('</module>', start)
    mod = s[start:end]
    if "USB Headset Out" in mod:
        sys.exit("schon gepatcht")
    mod = mod.replace("            </devicePorts>", PORTS + "            </devicePorts>", 1)
    mod = mod.replace("            </routes>", ROUTES + "            </routes>", 1)
    old = 'sources="Built-In Mic,Built-In Back Mic,Wired Headset Mic,BT SCO Headset Mic"'
    if old not in mod:
        sys.exit("Mikrofon-Route nicht gefunden")
    mod = mod.replace(old, old[:-1] + ',USB Device In,USB Headset In"', 1)
    open(dst, "w", encoding="utf-8").write(s[:start] + mod + s[end:])
    print("Richtlinie gepatcht")

def prop(src, dst):
    s = open(src, encoding="utf-8").read()
    if "ro.vendor.audio.sdk.fluencetype=none" not in s:
        sys.exit("fluencetype-Zeile nicht gefunden")
    s = s.replace("ro.vendor.audio.sdk.fluencetype=none", "ro.vendor.audio.sdk.fluencetype=fluence", 1)
    open(dst, "w", encoding="utf-8").write(s)
    print("Fluence an")

if __name__ == "__main__":
    if sys.argv[1] == "--prop":
        prop(sys.argv[2], sys.argv[3])
    else:
        policy(sys.argv[1], sys.argv[2])
